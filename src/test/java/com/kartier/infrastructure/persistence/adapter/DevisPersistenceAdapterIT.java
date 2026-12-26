package com.kartier.infrastructure.persistence.adapter;

import com.kartier.domain.exception.ConflitDevisException;
import com.kartier.domain.model.CategorieService;
import com.kartier.domain.model.Demande;
import com.kartier.domain.model.Devis;
import com.kartier.domain.model.StatutDemande;
import com.kartier.domain.model.StatutDevis;
import com.kartier.domain.model.pagination.Pagination;
import com.kartier.domain.model.pagination.Tranche;
import com.kartier.support.AvecPostgresReel;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.Supplier;

import static java.util.concurrent.TimeUnit.SECONDS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * {@code DevisPersistenceAdapter} sur PostgreSQL réel, migrations Flyway jouées (V13 comprise). Ce qu'un faux ne
 * peut pas prouver : l'index unique partiel « un seul devis actif par demande », la mise à jour conditionnelle qui
 * empêche d'écraser un devis clos entre-temps, la traduction de ces deux cas en {@link ConflitDevisException} (et
 * seulement d'eux), y compris quand la seconde transaction est réellement bloquée par la première ; l'aller-retour
 * sans perte de précision des dates, l'ordre de l'historique et la protection des devis contre la suppression de
 * leur demande.
 *
 * <p>Chaque écriture passe dans sa propre transaction, comme depuis un use case : pas de transaction de test
 * englobante qui masquerait un échec au commit ou laisserait la connexion dans un état avorté.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(DevisPersistenceAdapter.class)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class DevisPersistenceAdapterIT extends AvecPostgresReel {

    private static final LocalDateTime T0 = LocalDateTime.of(2026, 12, 20, 9, 30, 15, 123_456_789);

    @Autowired
    private DevisPersistenceAdapter adapter;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private TransactionTemplate transaction;
    private UUID client;
    private UUID prestataire;
    private Demande demande;

    @BeforeEach
    void donnees() {
        transaction = new TransactionTemplate(transactionManager);
        client = utilisateur("CLIENT");
        prestataire = utilisateur("PRESTATAIRE");
        demande = demande(client, prestataire);
    }

    @Test
    @DisplayName("ajouter : identifiant attribué, et le devis relu est identique à celui renvoyé (dates à la microseconde)")
    void ajouterPuisRelire() {
        Devis ajoute = dansUneTransaction(() -> adapter.ajouter(propose(25_000, T0)));

        assertThat(ajoute.getId()).isNotNull();
        assertThat(adapter.findById(ajoute.getId())).get().usingRecursiveComparison().isEqualTo(ajoute);
        assertThat(ajoute.getProposeLe()).isEqualTo(T0.withNano(123_456_000));
        assertThat(ajoute.getStatut()).isEqualTo(StatutDevis.PROPOSE);
    }

    @Test
    @DisplayName("un seul devis actif par demande : un second devis en attente est refusé (409), la base n'en garde qu'un")
    void unSeulDevisEnAttente() {
        dansUneTransaction(() -> adapter.ajouter(propose(25_000, T0)));

        assertThatThrownBy(() -> dansUneTransaction(() -> adapter.ajouter(propose(30_000, T0.plusMinutes(1)))))
            .isInstanceOf(ConflitDevisException.class);
        assertThat(nombreDeDevis()).isEqualTo(1);
    }

    @Test
    @DisplayName("un devis accepté occupe la demande : aucun nouveau devis ne peut y être ajouté")
    void devisAccepteOccupeLaDemande() {
        Devis ajoute = dansUneTransaction(() -> adapter.ajouter(propose(25_000, T0)));
        dansUneTransaction(() -> adapter.cloturer(ajoute.accepter(demande, client, T0.plusDays(1))));

        assertThatThrownBy(() -> dansUneTransaction(() -> adapter.ajouter(propose(30_000, T0.plusDays(2)))))
            .isInstanceOf(ConflitDevisException.class);
        assertThat(adapter.findActifByDemandeId(demande.getId())).get()
            .extracting(Devis::getStatut).isEqualTo(StatutDevis.ACCEPTE);
    }

    @Test
    @DisplayName("un devis refusé ou remplacé libère la demande : un nouveau devis peut être ajouté")
    void devisClosLibereLaDemande() {
        Devis premier = dansUneTransaction(() -> adapter.ajouter(propose(25_000, T0)));
        dansUneTransaction(() -> adapter.cloturer(premier.refuser(demande, client, T0.plusHours(1))));
        Devis second = dansUneTransaction(() -> adapter.ajouter(propose(22_000, T0.plusHours(2))));
        dansUneTransaction(() -> adapter.cloturer(second.remplacer(T0.plusHours(3))));

        Devis troisieme = dansUneTransaction(() -> adapter.ajouter(propose(20_000, T0.plusHours(3))));

        assertThat(adapter.findActifByDemandeId(demande.getId())).get().usingRecursiveComparison().isEqualTo(troisieme);
        assertThat(nombreDeDevis()).isEqualTo(3);
    }

    @Test
    @DisplayName("cloturer n'écrit que sur un devis encore en attente : une lecture périmée ne peut pas écraser une acceptation")
    void cloturerEstConditionnel() {
        Devis ajoute = dansUneTransaction(() -> adapter.ajouter(propose(25_000, T0)));
        Devis lecturePerimee = adapter.findById(ajoute.getId()).orElseThrow();
        Devis accepte = dansUneTransaction(() -> adapter.cloturer(ajoute.accepter(demande, client, T0.plusDays(1))));

        assertThatThrownBy(() -> dansUneTransaction(() -> adapter.cloturer(lecturePerimee.remplacer(T0.plusDays(2)))))
            .isInstanceOf(ConflitDevisException.class);
        assertThat(adapter.findById(ajoute.getId())).get().usingRecursiveComparison().isEqualTo(accepte);
    }

    @Test
    @DisplayName("concurrence réelle : un remplacement bloqué par une acceptation en cours échoue (409) au lieu de l'écraser")
    void remplacementBloqueParUneAcceptationEnCours() throws Exception {
        Devis ajoute = dansUneTransaction(() -> adapter.ajouter(propose(25_000, T0)));
        Devis accepte = ajoute.accepter(demande, client, T0.plusDays(1));
        Devis remplace = ajoute.remplacer(T0.plusDays(2));

        Throwable echecDeLaSeconde = deuxTransactionsConcurrentes(
            () -> adapter.cloturer(accepte),
            () -> adapter.cloturer(remplace));

        assertThat(echecDeLaSeconde).isInstanceOf(ConflitDevisException.class);
        assertThat(adapter.findById(ajoute.getId())).get().usingRecursiveComparison().isEqualTo(accepte);
    }

    @Test
    @DisplayName("concurrence réelle : un ajout bloqué par un autre ajout en cours sur la même demande échoue (409)")
    void ajoutBloqueParUnAutreAjoutEnCours() throws Exception {
        Throwable echecDeLaSeconde = deuxTransactionsConcurrentes(
            () -> adapter.ajouter(propose(25_000, T0)),
            () -> adapter.ajouter(propose(30_000, T0.plusMinutes(1))));

        assertThat(echecDeLaSeconde).isInstanceOf(ConflitDevisException.class);
        assertThat(nombreDeDevis()).isEqualTo(1);
        assertThat(adapter.findActifByDemandeId(demande.getId())).get()
            .extracting(Devis::getMontantXof).isEqualTo(25_000L);
    }

    @Test
    @DisplayName("cloturer un devis inexistant : conflit, rien n'est écrit")
    void cloturerUnDevisInexistant() {
        Devis fantome = propose(25_000, T0).toBuilder().id(UUID.randomUUID()).build();

        assertThatThrownBy(() -> dansUneTransaction(() -> adapter.cloturer(fantome.remplacer(T0.plusDays(1)))))
            .isInstanceOf(ConflitDevisException.class);
        assertThat(nombreDeDevis()).isZero();
    }

    @Test
    @DisplayName("seule la violation de l'unicité devient un conflit : les autres contraintes restent des erreurs franches")
    void autresContraintesNonTraduites() {
        Devis montantNul = propose(25_000, T0).toBuilder().montantXof(0).build();
        Devis demandeInconnue = propose(25_000, T0).toBuilder().demandeId(UUID.randomUUID()).build();

        assertThatThrownBy(() -> dansUneTransaction(() -> adapter.ajouter(montantNul)))
            .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> dansUneTransaction(() -> adapter.ajouter(demandeInconnue)))
            .isInstanceOf(DataIntegrityViolationException.class);
        assertThat(nombreDeDevis()).isZero();
    }

    @Test
    @DisplayName("l'historique d'une demande : le plus récent d'abord, sans les devis des autres demandes")
    void historique() {
        Devis premier = dansUneTransaction(() -> adapter.ajouter(propose(25_000, T0)));
        Devis premierRemplace = dansUneTransaction(() -> adapter.cloturer(premier.remplacer(T0.plusHours(1))));
        Devis second = dansUneTransaction(() -> adapter.ajouter(propose(30_000, T0.plusHours(1))));
        Demande autre = demande(client, prestataire);
        dansUneTransaction(() -> adapter.ajouter(Devis.proposer(autre, prestataire, 5_000, "Autre", T0.plusHours(2))));

        assertThat(adapter.findByDemandeId(demande.getId(), Pagination.premiere()).elements())
            .usingRecursiveFieldByFieldElementComparator()
            .containsExactly(second, premierRemplace);
        assertThat(adapter.findActifByDemandeId(demande.getId())).get().usingRecursiveComparison().isEqualTo(second);
        assertThat(adapter.findByDemandeId(UUID.randomUUID(), Pagination.premiere()).elements()).isEmpty();
        assertThat(adapter.findActifByDemandeId(UUID.randomUUID())).isEmpty();
    }

    @Test
    @DisplayName("l'historique par pages (#32) : dates égales départagées par l'identifiant, dans l'ordre de PostgreSQL ; en suivant "
        + "les curseurs, chaque devis une fois ; jamais ceux d'une autre demande")
    void historiqueParPages() {
        for (int i = 0; i < 4; i++) {
            insererRemplace(demande, T0.minusDays(i < 3 ? 1 : 2));
        }
        dansUneTransaction(() -> adapter.ajouter(propose(30_000, T0)));
        insererRemplace(demande(client, prestataire), T0.minusDays(1));
        List<UUID> oracle = jdbc.queryForList(
            "SELECT id FROM devis WHERE demande_id = ? ORDER BY propose_le DESC, id DESC", UUID.class, demande.getId());

        List<UUID> lus = new ArrayList<>();
        List<Integer> tailles = new ArrayList<>();
        Pagination pagination = new Pagination(2, null);
        for (int garde = 0; garde < 10; garde++) {
            Tranche<Devis> page = adapter.findByDemandeId(demande.getId(), pagination);
            page.elements().forEach(devis -> lus.add(devis.getId()));
            tailles.add(page.elements().size());
            if (page.curseurSuivant().isEmpty()) {
                break;
            }
            pagination = new Pagination(2, page.suivant());
        }

        assertThat(oracle).hasSize(5);
        assertThat(tailles).containsExactly(2, 2, 1);
        assertThat(lus).as("le devis actif d'abord, puis l'historique, ni doublon ni oubli").isEqualTo(oracle);
    }

    @Test
    @DisplayName("une demande qui a des devis ne peut pas être supprimée : un devis est une pièce commerciale")
    void suppressionDeLaDemandeRefusee() {
        dansUneTransaction(() -> adapter.ajouter(propose(25_000, T0)));

        assertThatThrownBy(() -> jdbc.update("DELETE FROM demandes WHERE id = ?", demande.getId()))
            .isInstanceOf(DataIntegrityViolationException.class);
        assertThat(nombreDeDevis()).isEqualTo(1);
    }

    @Test
    @DisplayName("les écritures exigent la transaction du use case appelant")
    void ecrituresHorsTransactionRefusees() {
        assertThatThrownBy(() -> adapter.ajouter(propose(25_000, T0)))
            .isInstanceOf(IllegalTransactionStateException.class);
        assertThat(nombreDeDevis()).isZero();
    }

    private Devis propose(long montant, LocalDateTime le) {
        return Devis.proposer(demande, prestataire, montant, "Remplacement du siphon", le);
    }

    private <T> T dansUneTransaction(Supplier<T> ecriture) {
        return transaction.execute(statut -> ecriture.get());
    }

    /**
     * Joue {@code premiere} dans une transaction laissée ouverte, lance {@code seconde} dans une autre transaction,
     * attend que PostgreSQL montre celle-ci <b>bloquée sur un verrou</b>, puis valide la première. Sans ce blocage
     * constaté, le test ne prouverait que le cas séquentiel.
     *
     * @return l'exception levée par la seconde transaction, ou {@code null} si elle a réussi
     */
    private Throwable deuxTransactionsConcurrentes(Supplier<Object> premiere, Supplier<Object> seconde) throws Exception {
        CountDownLatch premiereEcrite = new CountDownLatch(1);
        CountDownLatch validerLaPremiere = new CountDownLatch(1);
        ExecutorService fils = Executors.newFixedThreadPool(2);
        try {
            Future<Object> enCours = fils.submit(() -> transaction.execute(statut -> {
                Object resultat = premiere.get();
                premiereEcrite.countDown();
                attendre(validerLaPremiere);
                return resultat;
            }));
            assertThat(premiereEcrite.await(30, SECONDS)).as("première écriture effectuée").isTrue();
            Future<Object> bloquee = fils.submit(() -> transaction.execute(statut -> seconde.get()));
            attendreUneTransactionBloqueeSurUnVerrou();
            validerLaPremiere.countDown();
            enCours.get(30, SECONDS);
            try {
                bloquee.get(30, SECONDS);
                return null;
            } catch (ExecutionException echec) {
                return echec.getCause();
            }
        } finally {
            validerLaPremiere.countDown();
            fils.shutdownNow();
        }
    }

    private void attendreUneTransactionBloqueeSurUnVerrou() throws InterruptedException {
        long limite = System.nanoTime() + SECONDS.toNanos(30);
        while (System.nanoTime() < limite) {
            Integer bloquees = jdbc.queryForObject("SELECT count(*) FROM pg_stat_activity "
                + "WHERE datname = current_database() AND wait_event_type = 'Lock'", Integer.class);
            if (bloquees != null && bloquees > 0) {
                return;
            }
            Thread.sleep(20);
        }
        throw new AssertionError("la seconde transaction n'a jamais attendu de verrou : le test ne prouverait rien");
    }

    private static void attendre(CountDownLatch signal) {
        try {
            if (!signal.await(30, SECONDS)) {
                throw new IllegalStateException("signal non reçu dans le délai");
            }
        } catch (InterruptedException interruption) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(interruption);
        }
    }

    /** Devis remplacé de la demande, proposé à {@code le} et clos une heure après, inséré en JDBC. */
    private void insererRemplace(Demande concernee, LocalDateTime le) {
        jdbc.update("""
            INSERT INTO devis (id, demande_id, prestataire_id, montant_xof, description, statut, propose_le, expire_le, cloture_le)
            VALUES (?, ?, ?, 20000, 'Devis remplacé', 'REMPLACE', ?, ?, ?)""",
            UUID.randomUUID(), concernee.getId(), prestataire, Timestamp.valueOf(le), Timestamp.valueOf(le.plusDays(7)),
            Timestamp.valueOf(le.plusHours(1)));
    }

    private int nombreDeDevis() {
        Integer nombre = jdbc.queryForObject("SELECT count(*) FROM devis WHERE demande_id = ?", Integer.class, demande.getId());
        return nombre == null ? 0 : nombre;
    }

    private UUID utilisateur(String role) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO users (id, nom, email, password, role) VALUES (?, ?, ?, ?, ?)",
            id, "Utilisateur " + role, id + "@example.test", "!aucune-connexion", role);
        return id;
    }

    private Demande demande(UUID clientId, UUID prestataireId) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO demandes (id, client_id, prestataire_id, categorie, titre, statut) VALUES (?, ?, ?, ?, ?, ?)",
            id, clientId, prestataireId, "PLOMBERIE", "Fuite sous l'évier", "OUVERTE");
        return Demande.builder()
            .id(id)
            .clientId(clientId)
            .prestataireId(prestataireId)
            .categorie(CategorieService.PLOMBERIE)
            .titre("Fuite sous l'évier")
            .statut(StatutDemande.OUVERTE)
            .build();
    }
}
