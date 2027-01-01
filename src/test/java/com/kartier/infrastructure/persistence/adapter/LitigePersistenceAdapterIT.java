package com.kartier.infrastructure.persistence.adapter;

import com.kartier.domain.exception.ConflitLitigeException;
import com.kartier.domain.model.CategorieService;
import com.kartier.domain.model.Demande;
import com.kartier.domain.model.StatutDemande;
import com.kartier.domain.model.litige.BeneficiaireDecision;
import com.kartier.domain.model.litige.Litige;
import com.kartier.domain.model.litige.MotifLitige;
import com.kartier.domain.model.litige.StatutLitige;
import com.kartier.domain.model.pagination.Curseur;
import com.kartier.domain.model.pagination.Pagination;
import com.kartier.domain.model.pagination.Tranche;
import com.kartier.support.AvecPostgresReel;
import com.kartier.support.TransactionsConcurrentes;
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
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * {@code LitigePersistenceAdapter} sur PostgreSQL réel, migrations Flyway jouées (V19 comprise). Ce qu'un faux ne peut
 * pas prouver : les index uniques « un seul litige non retiré par demande » et « un litige par auteur et par demande »,
 * la mise à jour conditionnelle qui empêche d'écraser une transition concurrente, la traduction de ces cas en
 * {@link ConflitLitigeException} (et seulement d'eux), y compris quand la seconde transaction est réellement bloquée par
 * la première ; l'aller-retour sans perte de toutes les étapes et de la décision.
 *
 * <p>Chaque écriture passe dans sa propre transaction, comme depuis un use case.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(LitigePersistenceAdapter.class)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class LitigePersistenceAdapterIT extends AvecPostgresReel {

    private static final LocalDateTime T0 = LocalDateTime.of(2026, 12, 20, 9, 30, 15, 123_456_789);
    private static final String DESCRIPTION = "Le chauffe-eau fuit toujours depuis l'intervention de lundi.";
    private static final String MOTIVATION = "Photos à l'appui : fuite persistante, intervention non conforme au devis.";

    @Autowired
    private LitigePersistenceAdapter adapter;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private TransactionTemplate transaction;
    private UUID client;
    private UUID prestataire;
    private UUID admin;
    private Demande demande;

    @BeforeEach
    void donnees() {
        transaction = new TransactionTemplate(transactionManager);
        client = utilisateur("CLIENT");
        prestataire = utilisateur("PRESTATAIRE");
        admin = utilisateur("ADMIN");
        demande = demande();
    }

    @Test
    @DisplayName("ajouter : identifiant attribué ; le litige relu est identique à celui renvoyé (dates à la microseconde)")
    void ajouterPuisRelire() {
        Litige ajoute = dansUneTransaction(() -> adapter.ajouter(ouvrir(client, T0)));

        assertThat(ajoute.getId()).isNotNull();
        assertThat(ajoute.getOuvertLe()).isEqualTo(T0.withNano(123_456_000));
        assertThat(adapter.findById(ajoute.getId())).get().usingRecursiveComparison().isEqualTo(ajoute);
        assertThat(adapter.findById(UUID.randomUUID())).isEmpty();
    }

    @Test
    @DisplayName("tout le cycle est enregistré sans perte : médiation, arbitrage, décision partagée")
    void cycleComplet() {
        Litige ouvert = dansUneTransaction(() -> adapter.ajouter(ouvrir(client, T0)));
        Litige enMediation = dansUneTransaction(() -> adapter.enregistrer(ouvert,
            ouvert.escalader(demande, prestataire, T0.plusHours(1))));
        Litige enArbitrage = dansUneTransaction(() -> adapter.enregistrer(enMediation,
            enMediation.escalader(demande, client, T0.plusDays(4))));
        Litige tranche = dansUneTransaction(() -> adapter.enregistrer(enArbitrage,
            enArbitrage.resoudre(BeneficiaireDecision.PARTAGE, 40, MOTIVATION, admin, T0.plusDays(5))));

        assertThat(adapter.findById(ouvert.getId())).get().usingRecursiveComparison().isEqualTo(tranche);
        assertThat(tranche).hasNoNullFieldsOrProperties();
    }

    @Test
    @DisplayName("un seul litige non retiré par demande : un second est refusé (409), même après une décision ; un retrait libère")
    void unSeulLitigeNonRetire() {
        Litige duClient = dansUneTransaction(() -> adapter.ajouter(ouvrir(client, T0)));
        assertThatThrownBy(() -> dansUneTransaction(() -> adapter.ajouter(ouvrir(prestataire, T0))))
            .isInstanceOf(ConflitLitigeException.class)
            .extracting("motif").isEqualTo(ConflitLitigeException.Motif.MODIFICATION_CONCURRENTE);

        dansUneTransaction(() -> adapter.enregistrer(duClient, duClient.retirer(demande, client, T0.plusHours(1))));
        Litige duPrestataire = dansUneTransaction(() -> adapter.ajouter(ouvrir(prestataire, T0.plusHours(2))));
        Litige enMediation = dansUneTransaction(() -> adapter.enregistrer(duPrestataire,
            duPrestataire.escalader(demande, client, T0.plusHours(3))));
        dansUneTransaction(() -> adapter.enregistrer(enMediation,
            enMediation.resoudre(BeneficiaireDecision.CLIENT, null, MOTIVATION, admin, T0.plusHours(4))));

        UUID autreClient = utilisateur("CLIENT");
        Litige force = ouvrir(client, T0).toBuilder().auteurId(autreClient).build();
        assertThatThrownBy(() -> dansUneTransaction(() -> adapter.ajouter(force)))
            .isInstanceOf(ConflitLitigeException.class);
        assertThat(nombreDeLitiges()).isEqualTo(2);
    }

    @Test
    @DisplayName("un auteur n'a qu'un litige par demande, même retiré")
    void unLitigeParAuteur() {
        Litige ouvert = dansUneTransaction(() -> adapter.ajouter(ouvrir(client, T0)));
        dansUneTransaction(() -> adapter.enregistrer(ouvert, ouvert.retirer(demande, client, T0.plusHours(1))));

        assertThatThrownBy(() -> dansUneTransaction(() -> adapter.ajouter(ouvrir(client, T0.plusHours(2)))))
            .isInstanceOf(ConflitLitigeException.class);
        assertThat(nombreDeLitiges()).isEqualTo(1);
    }

    @Test
    @DisplayName("enregistrer n'écrit que si le statut lu est encore celui de la base : une lecture périmée n'écrase rien")
    void enregistrerEstConditionnel() {
        Litige ouvert = dansUneTransaction(() -> adapter.ajouter(ouvrir(client, T0)));
        Litige lecturePerimee = adapter.findById(ouvert.getId()).orElseThrow();
        Litige retire = dansUneTransaction(() -> adapter.enregistrer(ouvert, ouvert.retirer(demande, client, T0.plusHours(1))));

        assertThatThrownBy(() -> dansUneTransaction(() -> adapter.enregistrer(lecturePerimee,
            lecturePerimee.escalader(demande, prestataire, T0.plusHours(2)))))
            .isInstanceOf(ConflitLitigeException.class)
            .extracting("motif").isEqualTo(ConflitLitigeException.Motif.MODIFICATION_CONCURRENTE);
        assertThat(adapter.findById(ouvert.getId())).get().usingRecursiveComparison().isEqualTo(retire);

        Litige fantome = ouvert.toBuilder().id(UUID.randomUUID()).build();
        assertThatThrownBy(() -> dansUneTransaction(() -> adapter.enregistrer(fantome,
            fantome.retirer(demande, client, T0.plusHours(3)))))
            .isInstanceOf(ConflitLitigeException.class);
    }

    @Test
    @DisplayName("concurrence réelle : une escalade bloquée par un retrait en cours échoue (409) au lieu de l'écraser")
    void escaladeBloqueeParUnRetraitEnCours() throws Exception {
        Litige ouvert = dansUneTransaction(() -> adapter.ajouter(ouvrir(client, T0)));
        Litige retire = ouvert.retirer(demande, client, T0.plusHours(1));
        Litige escalade = ouvert.escalader(demande, prestataire, T0.plusHours(1));

        Throwable echecDeLaSeconde = new TransactionsConcurrentes(transaction, jdbc).jouer(
            () -> adapter.enregistrer(ouvert, retire),
            () -> adapter.enregistrer(ouvert, escalade));

        assertThat(echecDeLaSeconde).isInstanceOf(ConflitLitigeException.class);
        assertThat(adapter.findById(ouvert.getId())).get().usingRecursiveComparison().isEqualTo(retire);
    }

    @Test
    @DisplayName("concurrence réelle : une ouverture bloquée par une autre en cours sur la même demande échoue (409)")
    void ouvertureBloqueeParUneAutreEnCours() throws Exception {
        Throwable echecDeLaSeconde = new TransactionsConcurrentes(transaction, jdbc).jouer(
            () -> adapter.ajouter(ouvrir(client, T0)),
            () -> adapter.ajouter(ouvrir(prestataire, T0)));

        assertThat(echecDeLaSeconde).isInstanceOf(ConflitLitigeException.class);
        assertThat(nombreDeLitiges()).isEqualTo(1);
    }

    @Test
    @DisplayName("seules les violations d'unicité deviennent un conflit : les autres contraintes restent des erreurs franches")
    void autresContraintesNonTraduites() {
        Litige sansDecision = ouvrir(client, T0).toBuilder().statut(StatutLitige.RESOLVED).closLe(T0).build();
        Litige demandeInconnue = ouvrir(client, T0).toBuilder().demandeId(UUID.randomUUID()).build();

        assertThatThrownBy(() -> dansUneTransaction(() -> adapter.ajouter(sansDecision)))
            .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> dansUneTransaction(() -> adapter.ajouter(demandeInconnue)))
            .isInstanceOf(DataIntegrityViolationException.class);
        assertThat(nombreDeLitiges()).isZero();
    }

    @Test
    @DisplayName("litiges d'une demande : le plus récent d'abord ; file par statut : le plus ancien d'abord")
    void lectures() {
        Litige premier = dansUneTransaction(() -> adapter.ajouter(ouvrir(client, T0)));
        Litige premierRetire = dansUneTransaction(() -> adapter.enregistrer(premier, premier.retirer(demande, client, T0.plusHours(1))));
        Litige second = dansUneTransaction(() -> adapter.ajouter(ouvrir(prestataire, T0.plusHours(2))));
        Demande autre = demande();
        Litige ailleurs = dansUneTransaction(() -> adapter.ajouter(
            Litige.ouvrir(autre, List.of(), client, MotifLitige.RETARD_OU_ABSENCE, DESCRIPTION, T0.minusYears(30))));

        assertThat(adapter.findByDemandeId(demande.getId()))
            .usingRecursiveFieldByFieldElementComparator()
            .containsExactly(second, premierRetire);
        assertThat(adapter.findByDemandeId(UUID.randomUUID())).isEmpty();
        // La base est partagée par toutes les classes de test : on ne regarde que nos litiges.
        List<UUID> nosLitiges = List.of(premier.getId(), second.getId(), ailleurs.getId());
        assertThat(toute(Set.of(StatutLitige.OPEN, StatutLitige.CLOSED)).stream()
            .map(Litige::getId).filter(nosLitiges::contains).toList())
            .containsExactly(ailleurs.getId(), premier.getId(), second.getId());
        assertThat(toute(Set.of(StatutLitige.CLOSED)).stream()
            .map(Litige::getId).filter(nosLitiges::contains).toList())
            .containsExactly(premier.getId());
    }

    @Test
    @DisplayName("file par pages (#32) : dates d'ouverture égales départagées par l'identifiant, dans l'ordre de PostgreSQL ; en "
        + "suivant les curseurs, chaque litige une fois ; les autres statuts jamais")
    void fileParPages() {
        LocalDateTime jour = LocalDateTime.of(1988, 5, 5, 8, 0, 0, 750_000_000);
        List<UUID> miens = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            Demande concernee = demande();
            miens.add(dansUneTransaction(() -> adapter.ajouter(
                Litige.ouvrir(concernee, List.of(), client, MotifLitige.RETARD_OU_ABSENCE, DESCRIPTION, jour))).getId());
        }
        Demande derniere = demande();
        miens.add(dansUneTransaction(() -> adapter.ajouter(
            Litige.ouvrir(derniere, List.of(), client, MotifLitige.RETARD_OU_ABSENCE, DESCRIPTION, jour.plusHours(1)))).getId());
        Demande retiree = demande();
        Litige aRetirer = dansUneTransaction(() -> adapter.ajouter(
            Litige.ouvrir(retiree, List.of(), client, MotifLitige.RETARD_OU_ABSENCE, DESCRIPTION, jour.plusMinutes(30))));
        dansUneTransaction(() -> adapter.enregistrer(aRetirer, aRetirer.retirer(retiree, client, jour.plusMinutes(40))));
        List<UUID> oracle = jdbc.queryForList("""
            SELECT id FROM disputes WHERE statut = 'OPEN' AND ouvert_le BETWEEN ? AND ? ORDER BY ouvert_le, id""",
            UUID.class, Timestamp.valueOf(jour), Timestamp.valueOf(jour.plusHours(1)));
        // La file est partagée avec les autres tests : la lecture part d'une position juste avant le 5 mai 1988.
        Curseur avantMonJour = new Curseur(jour.toLocalDate().atStartOfDay(), new UUID(0, 0));

        Tranche<Litige> page = adapter.findByStatutIn(Set.of(StatutLitige.OPEN), new Pagination(2, avantMonJour));
        Tranche<Litige> suivante = adapter.findByStatutIn(Set.of(StatutLitige.OPEN), new Pagination(2, page.suivant()));
        List<UUID> lus = new ArrayList<>(page.elements().stream().map(Litige::getId).toList());
        lus.addAll(suivante.elements().stream().map(Litige::getId).toList());

        assertThat(oracle).containsExactlyInAnyOrderElementsOf(miens);
        assertThat(page.suivant()).isEqualTo(new Curseur(jour, oracle.get(1)));
        assertThat(lus).as("ordre (ouvert_le, id) croissant, ni doublon ni oubli, sans le litige retiré").isEqualTo(oracle);
    }

    @Test
    @DisplayName("première page de la file : les plus anciens ouverts, dates égales en tête départagées par l'identifiant, "
        + "exactement ceux de la requête équivalente de PostgreSQL")
    void premierePage() {
        for (int i = 0; i < 2; i++) {
            Demande ancienne = demande();
            dansUneTransaction(() -> adapter.ajouter(Litige.ouvrir(ancienne, List.of(), client, MotifLitige.RETARD_OU_ABSENCE,
                DESCRIPTION, LocalDateTime.of(1970, 1, 1, 0, 0, 0, 500_000_000))));
        }
        List<UUID> oracle = jdbc.queryForList(
            "SELECT id FROM disputes WHERE statut IN ('OPEN', 'CLOSED') ORDER BY ouvert_le, id LIMIT 3", UUID.class);

        Tranche<Litige> page = adapter.findByStatutIn(Set.of(StatutLitige.OPEN, StatutLitige.CLOSED), new Pagination(3, null));

        assertThat(page.elements()).extracting(Litige::getId).isEqualTo(oracle);
    }

    @Test
    @DisplayName("une demande qui porte un litige ne peut pas être supprimée")
    void suppressionDeLaDemandeRefusee() {
        dansUneTransaction(() -> adapter.ajouter(ouvrir(client, T0)));

        assertThatThrownBy(() -> jdbc.update("DELETE FROM demandes WHERE id = ?", demande.getId()))
            .isInstanceOf(DataIntegrityViolationException.class);
        assertThat(nombreDeLitiges()).isEqualTo(1);
    }

    @Test
    @DisplayName("les écritures exigent la transaction du use case appelant")
    void ecrituresHorsTransactionRefusees() {
        assertThatThrownBy(() -> adapter.ajouter(ouvrir(client, T0)))
            .isInstanceOf(IllegalTransactionStateException.class);
        Litige ouvert = dansUneTransaction(() -> adapter.ajouter(ouvrir(client, T0)));
        assertThatThrownBy(() -> adapter.enregistrer(ouvert, ouvert.retirer(demande, client, T0.plusHours(1))))
            .isInstanceOf(IllegalTransactionStateException.class);
    }

    private Litige ouvrir(UUID auteur, LocalDateTime le) {
        MotifLitige motif = auteur.equals(client) ? MotifLitige.PRESTATION_NON_CONFORME : MotifLitige.NON_PAIEMENT;
        // Ouverture contrôlée par le domaine sur une demande sans litige : l'adapter seul doit faire respecter l'unicité.
        return Litige.ouvrir(demande, List.of(), auteur, motif, DESCRIPTION, le);
    }

    /** Toute la file des statuts donnés, page après page (la base est partagée : elle peut dépasser une page). */
    private List<Litige> toute(Set<StatutLitige> statuts) {
        List<Litige> tous = new ArrayList<>();
        Pagination pagination = new Pagination(Pagination.TAILLE_MAX, null);
        for (int garde = 0; garde < 1_000; garde++) {
            Tranche<Litige> page = adapter.findByStatutIn(statuts, pagination);
            tous.addAll(page.elements());
            if (page.curseurSuivant().isEmpty()) {
                return tous;
            }
            pagination = new Pagination(Pagination.TAILLE_MAX, page.suivant());
        }
        throw new AssertionError("plus de 1 000 pages : les curseurs ne progressent pas");
    }

    private <T> T dansUneTransaction(Supplier<T> ecriture) {
        return transaction.execute(statut -> ecriture.get());
    }

    private int nombreDeLitiges() {
        Integer nombre = jdbc.queryForObject("SELECT count(*) FROM disputes WHERE demande_id = ?", Integer.class, demande.getId());
        return nombre == null ? 0 : nombre;
    }

    private UUID utilisateur(String role) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO users (id, nom, email, password, role) VALUES (?, ?, ?, ?, ?)",
            id, "Utilisateur " + role, id + "@example.test", "!aucune-connexion", role);
        return id;
    }

    /** Demande EN_COURS du client, prise par le prestataire. */
    private Demande demande() {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO demandes (id, client_id, prestataire_id, categorie, titre, statut) VALUES (?, ?, ?, ?, ?, ?)",
            id, client, prestataire, "PLOMBERIE", "Chauffe-eau qui fuit", "EN_COURS");
        return Demande.builder()
            .id(id)
            .clientId(client)
            .prestataireId(prestataire)
            .categorie(CategorieService.PLOMBERIE)
            .titre("Chauffe-eau qui fuit")
            .statut(StatutDemande.EN_COURS)
            .build();
    }
}
