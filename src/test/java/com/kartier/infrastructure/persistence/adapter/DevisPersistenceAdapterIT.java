package com.kartier.infrastructure.persistence.adapter;

import com.kartier.domain.exception.ConflitDevisException;
import com.kartier.domain.model.CategorieService;
import com.kartier.domain.model.Demande;
import com.kartier.domain.model.Devis;
import com.kartier.domain.model.StatutDemande;
import com.kartier.domain.model.StatutDevis;
import com.kartier.support.PostgresDeTest;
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

import java.time.LocalDateTime;
import java.util.UUID;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * {@code DevisPersistenceAdapter} sur PostgreSQL réel, migrations Flyway jouées (V13 comprise). Ce qu'un faux ne
 * peut pas prouver : l'index unique partiel « un seul devis actif par demande », la mise à jour conditionnelle qui
 * empêche d'écraser un devis clos entre-temps, la traduction de ces deux cas en {@link ConflitDevisException} (et
 * seulement d'eux), l'aller-retour sans perte de précision des dates, l'ordre de l'historique et la protection des
 * devis contre la suppression de leur demande.
 *
 * <p>Chaque écriture passe dans sa propre transaction, comme depuis un use case : pas de transaction de test
 * englobante qui masquerait un échec au commit ou laisserait la connexion dans un état avorté.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(DevisPersistenceAdapter.class)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class DevisPersistenceAdapterIT extends PostgresDeTest {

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

        assertThat(adapter.findByDemandeId(demande.getId()))
            .usingRecursiveFieldByFieldElementComparator()
            .containsExactly(second, premierRemplace);
        assertThat(adapter.findActifByDemandeId(demande.getId())).get().usingRecursiveComparison().isEqualTo(second);
        assertThat(adapter.findByDemandeId(UUID.randomUUID())).isEmpty();
        assertThat(adapter.findActifByDemandeId(UUID.randomUUID())).isEmpty();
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
