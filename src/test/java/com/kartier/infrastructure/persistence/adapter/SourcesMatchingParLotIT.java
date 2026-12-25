package com.kartier.infrastructure.persistence.adapter;

import com.kartier.domain.model.matching.ActiviteDemandes;
import com.kartier.domain.model.trustscore.BilanDemandes;
import com.kartier.domain.model.trustscore.BilanLitiges;
import com.kartier.domain.model.trustscore.StatistiquesEvaluations;
import com.kartier.support.AvecPostgresReel;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.entry;

/**
 * Sources du score de matching lues par lot (#13), sur PostgreSQL réel : chaque agrégat est rattaché à son prestataire,
 * le filtre de révélation (#7) et la limite de clôture des litiges (#9) tiennent à la microseconde près, et le lot rend
 * exactement ce que la lecture unitaire du Trust Score (#6) rend pour chacun.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({StatistiquesEvaluationsPersistenceAdapter.class, ActiviteDemandesPersistenceAdapter.class,
    CollaborationsPersistenceAdapter.class, BilanDemandesPersistenceAdapter.class, BilanLitigesPersistenceAdapter.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class SourcesMatchingParLotIT extends AvecPostgresReel {

    private static final LocalDateTime T = LocalDateTime.of(2026, 12, 25, 9, 0, 0, 123_456_000);

    @Autowired
    private StatistiquesEvaluationsPersistenceAdapter statistiques;

    @Autowired
    private ActiviteDemandesPersistenceAdapter activites;

    @Autowired
    private CollaborationsPersistenceAdapter collaborations;

    @Autowired
    private BilanDemandesPersistenceAdapter bilans;

    @Autowired
    private BilanLitigesPersistenceAdapter litiges;

    @Autowired
    private JdbcTemplate jdbc;

    private UUID p1;
    private UUID p2;
    private UUID p3;
    private Set<UUID> lot;

    @BeforeEach
    void prestataires() {
        p1 = utilisateur("PRESTATAIRE");
        p2 = utilisateur("PRESTATAIRE");
        p3 = utilisateur("PRESTATAIRE");
        lot = new LinkedHashSet<>(List.of(p1, p2, p3));
    }

    @Test
    @DisplayName("évaluations par lot : chaque cumul à son prestataire, seules les notes révélées à l'instant (bornes comprises)")
    void evaluationsParLot() {
        noteRecue(p1, 5, T);
        noteRecue(p1, 3, T.minusDays(1));
        noteRecue(p1, 1, T.plusNanos(1_000));
        noteRecue(p2, 2, T.minusDays(1));
        noteRecue(p2, 4, T);

        assertThat(statistiques.loadReveleesRecuesParLot(lot, T)).containsExactlyInAnyOrderEntriesOf(Map.of(
            p1, new StatistiquesEvaluations(2, 8),
            p2, new StatistiquesEvaluations(2, 6),
            p3, new StatistiquesEvaluations(0, 0)));
        assertThat(statistiques.loadReveleesRecuesParLot(lot, T.minusNanos(1_000))).containsExactlyInAnyOrderEntriesOf(Map.of(
            p1, new StatistiquesEvaluations(1, 3),
            p2, new StatistiquesEvaluations(1, 2),
            p3, new StatistiquesEvaluations(0, 0)));
        assertThat(statistiques.loadReveleesRecuesParLot(lot, T.plusDays(1)))
            .contains(entry(p1, new StatistiquesEvaluations(3, 9)));
        for (UUID prestataire : lot) {
            assertThat(statistiques.loadReveleesRecuesParLot(lot, T).get(prestataire))
                .as("lot et lecture unitaire du Trust Score pour %s", prestataire)
                .isEqualTo(statistiques.loadReveleesRecuesPar(prestataire, T));
        }
    }

    @Test
    @DisplayName("activité par lot : terminées, annulées et en cours de chaque prestataire, ouvertes ignorées ; bilan identique à la lecture unitaire")
    void activiteParLot() {
        demandes(p1, utilisateur("CLIENT"), "OUVERTE", 2);
        demandes(p1, utilisateur("CLIENT"), "EN_COURS", 3);
        demandes(p1, utilisateur("CLIENT"), "TERMINEE", 4);
        demandes(p1, utilisateur("CLIENT"), "ANNULEE", 1);
        demandes(p2, utilisateur("CLIENT"), "EN_COURS", 1);
        demandes(p2, utilisateur("CLIENT"), "TERMINEE", 2);

        assertThat(activites.loadPourPrestataires(lot)).containsExactlyInAnyOrderEntriesOf(Map.of(
            p1, new ActiviteDemandes(new BilanDemandes(4, 1), 3),
            p2, new ActiviteDemandes(new BilanDemandes(2, 0), 1),
            p3, ActiviteDemandes.AUCUNE));
        for (UUID prestataire : lot) {
            assertThat(activites.loadPourPrestataires(lot).get(prestataire).bilan())
                .as("lot et lecture unitaire du Trust Score pour %s", prestataire)
                .isEqualTo(bilans.loadPourPrestataire(prestataire));
        }
    }

    @Test
    @DisplayName("collaborations : terminées entre ce client et chaque prestataire, sauf celles qu'il a notées 1 ou 2, même cachées")
    void collaborationsParLot() {
        UUID client = utilisateur("CLIENT");
        UUID autreClient = utilisateur("CLIENT");
        // Avec p1 : non notée, notée 3, notée 5 (le prestataire a noté le client 1 : sans effet) comptent ;
        // notée 2 (pas encore révélée) et notée 1 ne comptent pas ; en cours, annulée, ou d'un autre client non plus.
        demandes(p1, client, "TERMINEE", 1);
        noteDuClient(demande(p1, client, "TERMINEE"), client, p1, 3, T.minusDays(1));
        UUID mutuelle = demande(p1, client, "TERMINEE");
        noteDuClient(mutuelle, client, p1, 5, T.minusDays(1));
        noteDuClient(mutuelle, p1, client, 1, T.minusDays(1));
        noteDuClient(demande(p1, client, "TERMINEE"), client, p1, 2, T.plusDays(3));
        noteDuClient(demande(p1, client, "TERMINEE"), client, p1, 1, T.minusDays(1));
        demandes(p1, client, "EN_COURS", 1);
        demandes(p1, client, "ANNULEE", 1);
        demandes(p1, autreClient, "TERMINEE", 2);
        demandes(p2, client, "TERMINEE", 1);

        assertThat(collaborations.compterReussies(client, lot)).containsExactlyInAnyOrderEntriesOf(Map.of(
            p1, 3L,
            p2, 1L,
            p3, 0L));
        assertThat(collaborations.compterReussies(autreClient, lot)).containsExactlyInAnyOrderEntriesOf(Map.of(
            p1, 2L,
            p2, 0L,
            p3, 0L));
    }

    @Test
    @DisplayName("litiges par lot (#9) : chaque bilan à son prestataire, limite incluse ; identique à la lecture unitaire du Trust Score")
    void litigesParLot() {
        UUID admin = utilisateur("ADMIN");
        UUID client = utilisateur("CLIENT");
        LocalDateTime limite = T.minusDays(7);
        // p1 : 3 propres, 1 perdue (100), 1 partagée à 40 % (60 perdus), 1 au litige retiré (propre) ; exclues : close
        // depuis moins de 7 jours, litige encore ouvert.
        for (int i = 0; i < 3; i++) {
            demande(p1, client, "TERMINEE", T.minusDays(8));
        }
        tranche(demande(p1, client, "TERMINEE", T.minusDays(8)), client, admin, "CLIENT", 0);
        tranche(demande(p1, client, "EN_COURS", T.minusDays(20)), client, admin, "PARTAGE", 40);
        retire(demande(p1, client, "TERMINEE", T.minusDays(8)), client);
        demande(p1, client, "TERMINEE", T.minusDays(2));
        ouvert(demande(p1, client, "TERMINEE", T.minusDays(8)), client);
        // p2 : close à la limite (compte), une microseconde après (ne compte pas), un litige gagné (0 perdu).
        demande(p2, client, "TERMINEE", limite);
        demande(p2, client, "TERMINEE", limite.plusNanos(1_000));
        tranche(demande(p2, client, "TERMINEE", T.minusDays(9)), client, admin, "PRESTATAIRE", 100);

        assertThat(litiges.loadPourPrestataires(lot, limite)).containsExactlyInAnyOrderEntriesOf(Map.of(
            p1, new BilanLitiges(6, 160),
            p2, new BilanLitiges(2, 0),
            p3, new BilanLitiges(0, 0)));
        for (LocalDateTime instant : List.of(limite, limite.plusNanos(1_000), T)) {
            for (UUID prestataire : lot) {
                assertThat(litiges.loadPourPrestataires(lot, instant).get(prestataire))
                    .as("lot et lecture unitaire du Trust Score pour %s à %s", prestataire, instant)
                    .isEqualTo(litiges.loadPourPrestataire(prestataire, instant));
            }
        }
    }

    private void ouvert(UUID demande, UUID auteur) {
        jdbc.update("""
            INSERT INTO disputes (demande_id, auteur_id, role_auteur, motif, description, statut, ouvert_le)
            VALUES (?, ?, 'CLIENT', 'PRESTATION_NON_CONFORME', 'Le chauffe-eau fuit toujours.', 'OPEN', ?)
            """, demande, auteur, T.minusDays(6));
    }

    private void retire(UUID demande, UUID auteur) {
        jdbc.update("""
            INSERT INTO disputes (demande_id, auteur_id, role_auteur, motif, description, statut, ouvert_le, clos_le)
            VALUES (?, ?, 'CLIENT', 'PRESTATION_NON_CONFORME', 'Le chauffe-eau fuit toujours.', 'CLOSED', ?, ?)
            """, demande, auteur, T.minusDays(6), T.minusDays(6).plusHours(1));
    }

    private void tranche(UUID demande, UUID auteur, UUID admin, String enFaveurDe, int partPrestataire) {
        jdbc.update("""
            INSERT INTO disputes (demande_id, auteur_id, role_auteur, motif, description, statut, ouvert_le,
                                  mediation_le, mediation_demandee_par, clos_le,
                                  en_faveur_de, part_prestataire_pourcent, motivation, decide_par)
            VALUES (?, ?, 'CLIENT', 'PRESTATION_NON_CONFORME', 'Le chauffe-eau fuit toujours.', 'RESOLVED', ?,
                    ?, 'DEFENDEUR', ?, ?, ?, 'Décision motivée par les pièces du dossier.', ?)
            """, demande, auteur, T.minusDays(6), T.minusDays(5), T.minusDays(4), enFaveurDe, partPrestataire, admin);
    }

    private UUID utilisateur(String role) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO users (id, nom, email, password, role) VALUES (?, ?, ?, '!aucune-connexion', ?)",
            id, "Utilisateur " + role, id + "@example.test", role);
        return id;
    }

    private void demandes(UUID prestataire, UUID client, String statut, int nombre) {
        for (int i = 0; i < nombre; i++) {
            demande(prestataire, client, statut);
        }
    }

    private UUID demande(UUID prestataire, UUID client, String statut) {
        return demande(prestataire, client, statut, T.minusDays(2));
    }

    /** Demande mise à jour (close, si elle est terminée) à {@code majLe}. */
    private UUID demande(UUID prestataire, UUID client, String statut, LocalDateTime majLe) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO demandes (id, client_id, prestataire_id, categorie, titre, statut, created_at, updated_at) "
            + "VALUES (?, ?, ?, 'PLOMBERIE', 'Fuite', ?, ?, ?)", id, client, prestataire, statut, majLe.minusDays(3), majLe);
        return id;
    }

    /** Une note reçue par {@code prestataire}, d'un nouveau client, sur une nouvelle demande terminée. */
    private void noteRecue(UUID prestataire, int note, LocalDateTime revelation) {
        UUID client = utilisateur("CLIENT");
        noteDuClient(demande(prestataire, client, "TERMINEE"), client, prestataire, note, revelation);
    }

    private void noteDuClient(UUID demande, UUID evaluateur, UUID evalue, int note, LocalDateTime revelation) {
        jdbc.update("INSERT INTO evaluations (demande_id, evaluateur_id, evalue_id, note, created_at, revealed_at) "
            + "VALUES (?, ?, ?, ?, ?, ?)", demande, evaluateur, evalue, note, T.minusDays(2), revelation);
    }
}
