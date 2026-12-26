package com.kartier.infrastructure.persistence.adapter;

import com.kartier.domain.model.statistiques.DemandesParStatut;
import com.kartier.domain.model.statistiques.FenetreStatistiques;
import com.kartier.domain.model.statistiques.PeriodeStatistiques;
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

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.UUID;

import static com.kartier.domain.model.StatutDemande.ANNULEE;
import static com.kartier.domain.model.StatutDemande.EN_COURS;
import static com.kartier.domain.model.StatutDemande.OUVERTE;
import static com.kartier.domain.model.StatutDemande.TERMINEE;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Relevé des demandes reçues par un prestataire (#27) sur PostgreSQL réel, jeu de données construit à la main : demandes
 * adressées au prestataire et reçues ({@code created_at}) dans [début, fin], bornes incluses à la microseconde, comptées par
 * statut actuel, avec la somme de leur devis accepté. N'entrent pas : les demandes d'un autre prestataire, celles adressées à
 * personne, celles où le prestataire est client, celles reçues avant le début ou après la fin, et tout devis proposé, refusé
 * ou remplacé. Le montant d'une demande annulée est relevé (le domaine l'écarte) : la requête ne fait qu'agréger.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(DemandesRecuesParStatutPersistenceAdapter.class)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class DemandesRecuesParStatutPersistenceAdapterIT extends AvecPostgresReel {

    private static final LocalDateTime FIN = LocalDateTime.of(2026, 12, 26, 10, 0, 0, 123_456_000);
    private static final FenetreStatistiques TRENTE_JOURS = FenetreStatistiques.finissantA(PeriodeStatistiques.TRENTE_JOURS, FIN);
    private static final FenetreStatistiques SEPT_JOURS = FenetreStatistiques.finissantA(PeriodeStatistiques.SEPT_JOURS, FIN);
    private static final FenetreStatistiques TOUT = FenetreStatistiques.finissantA(PeriodeStatistiques.TOUT, FIN);

    @Autowired
    private DemandesRecuesParStatutPersistenceAdapter adapter;

    @Autowired
    private JdbcTemplate jdbc;

    private UUID client;
    private UUID prestataire;
    private UUID autre;

    @BeforeEach
    void donnees() {
        client = utilisateur("CLIENT");
        prestataire = utilisateur("PRESTATAIRE");
        autre = utilisateur("PRESTATAIRE");

        // Reçues il y a 3 jours (dans 7j, 30j et tout).
        devis(demande(prestataire, "OUVERTE", FIN.minusDays(3)), "ACCEPTE", 10_000);        // devis accepté avant la réponse
        devis(demande(prestataire, "OUVERTE", FIN.minusDays(3)), "PROPOSE", 99_000);        // devis seulement proposé
        devis(demande(prestataire, "EN_COURS", FIN.minusDays(3)), "ACCEPTE", 20_000);
        // Reçues il y a 10 jours (dans 30j et tout).
        UUID refuseeAcceptee = demande(prestataire, "EN_COURS", FIN.minusDays(10));
        devis(avecDevisRefuse(refuseeAcceptee), "ACCEPTE", 25_000);
        demande(prestataire, "EN_COURS", FIN.minusDays(10));
        devis(demande(prestataire, "TERMINEE", FIN.minusDays(10)), "ACCEPTE", 40_000);
        UUID remplacee = demande(prestataire, "TERMINEE", FIN.minusDays(10));
        devis(remplacee, "REMPLACE", 33_000);
        devis(remplacee, "ACCEPTE", 45_000);
        demande(prestataire, "TERMINEE", FIN.minusDays(10));
        demande(prestataire, "TERMINEE", FIN.minusDays(10));
        devis(demande(prestataire, "ANNULEE", FIN.minusDays(10)), "ACCEPTE", 80_000);      // annulée après accord sur le prix
        demande(prestataire, "ANNULEE", FIN.minusDays(10));
        // Bornes : le début et la fin sont inclus, à la microseconde.
        devis(demande(prestataire, "TERMINEE", FIN.minusDays(30)), "ACCEPTE", 1_000);
        demande(prestataire, "OUVERTE", FIN);
        // Hors de la fenêtre de 30 jours : une microseconde avant son début, et après la fin (instant du calcul).
        devis(demande(prestataire, "TERMINEE", FIN.minusDays(30).minusNanos(1_000)), "ACCEPTE", 500_000);
        devis(demande(prestataire, "EN_COURS", FIN.plusNanos(1_000)), "ACCEPTE", 300_000);
        // Reçues il y a 60 jours (tout seulement).
        devis(demande(prestataire, "TERMINEE", FIN.minusDays(60)), "ACCEPTE", 7_000);
        demande(prestataire, "ANNULEE", FIN.minusDays(60));

        // Jamais comptées pour le prestataire : un autre prestataire, une demande adressée à personne, le prestataire client.
        devis(demande(autre, "TERMINEE", FIN.minusDays(3)), "ACCEPTE", 900_000);
        demande(autre, "OUVERTE", FIN.minusDays(3));
        demande(null, "OUVERTE", FIN.minusDays(3));
        demandeDe(prestataire, autre, "TERMINEE", FIN.minusDays(3));
    }

    @Test
    @DisplayName("30j : par statut actuel, devis accepté seulement, bornes incluses, rien d'autrui")
    void trenteJours() {
        assertThat(adapter.loadPourPrestataire(prestataire, TRENTE_JOURS)).containsExactlyInAnyOrder(
            new DemandesParStatut(OUVERTE, 3, 10_000),
            new DemandesParStatut(EN_COURS, 3, 45_000),
            new DemandesParStatut(TERMINEE, 5, 86_000),
            new DemandesParStatut(ANNULEE, 2, 80_000));
    }

    @Test
    @DisplayName("7j : seulement les demandes reçues depuis 7 jours, fin incluse")
    void septJours() {
        assertThat(adapter.loadPourPrestataire(prestataire, SEPT_JOURS)).containsExactlyInAnyOrder(
            new DemandesParStatut(OUVERTE, 3, 10_000),
            new DemandesParStatut(EN_COURS, 1, 20_000));
    }

    @Test
    @DisplayName("tout : aucune borne basse ; une demande datée après l'instant du calcul reste exclue")
    void tout() {
        assertThat(adapter.loadPourPrestataire(prestataire, TOUT)).containsExactlyInAnyOrder(
            new DemandesParStatut(OUVERTE, 3, 10_000),
            new DemandesParStatut(EN_COURS, 3, 45_000),
            new DemandesParStatut(TERMINEE, 7, 593_000),
            new DemandesParStatut(ANNULEE, 3, 80_000));
    }

    @Test
    @DisplayName("un autre prestataire n'a que ses propres demandes")
    void autrePrestataire() {
        assertThat(adapter.loadPourPrestataire(autre, TRENTE_JOURS)).containsExactlyInAnyOrder(
            new DemandesParStatut(OUVERTE, 1, 0),
            new DemandesParStatut(TERMINEE, 2, 900_000));
    }

    @Test
    @DisplayName("aucune demande : relevé vide")
    void aucune() {
        assertThat(adapter.loadPourPrestataire(utilisateur("PRESTATAIRE"), TOUT)).isEmpty();
    }

    /** Ajoute à la demande un devis refusé, avant son devis accepté : la demande ne doit compter qu'une fois. */
    private UUID avecDevisRefuse(UUID demande) {
        devis(demande, "REFUSE", 77_000);
        return demande;
    }

    private UUID demande(UUID prestataireId, String statut, LocalDateTime recueLe) {
        return demandeDe(client, prestataireId, statut, recueLe);
    }

    private UUID demandeDe(UUID clientId, UUID prestataireId, String statut, LocalDateTime recueLe) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
            INSERT INTO demandes (id, client_id, prestataire_id, categorie, titre, statut, created_at, updated_at)
            VALUES (?, ?, ?, 'PLOMBERIE', 'Chauffe-eau qui fuit', ?, ?, ?)
            """, id, clientId, prestataireId, statut, ts(recueLe), ts(recueLe.plusHours(1)));
        return id;
    }

    /** Devis du prestataire de la demande ; daté de sa réception (la date d'un devis n'entre pas dans le relevé). */
    private void devis(UUID demande, String statut, long montant) {
        UUID prestataireId = jdbc.queryForObject("SELECT prestataire_id FROM demandes WHERE id = ?", UUID.class, demande);
        LocalDateTime proposeLe = jdbc.queryForObject("SELECT created_at FROM demandes WHERE id = ?", Timestamp.class, demande)
            .toLocalDateTime();
        jdbc.update("""
            INSERT INTO devis (id, demande_id, prestataire_id, montant_xof, description, statut, propose_le, expire_le, cloture_le)
            VALUES (?, ?, ?, ?, 'Remplacement du joint et de la vanne', ?, ?, ?, ?)
            """, UUID.randomUUID(), demande, prestataireId, montant, statut, ts(proposeLe), ts(proposeLe.plusDays(7)),
            "PROPOSE".equals(statut) ? null : ts(proposeLe.plusMinutes(30)));
    }

    private UUID utilisateur(String role) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO users (id, nom, email, password, role) VALUES (?, ?, ?, ?, ?)",
            id, "Utilisateur " + role, id + "@example.test", "!aucune-connexion", role);
        return id;
    }

    private static Timestamp ts(LocalDateTime t) {
        return t == null ? null : Timestamp.valueOf(t);
    }
}
