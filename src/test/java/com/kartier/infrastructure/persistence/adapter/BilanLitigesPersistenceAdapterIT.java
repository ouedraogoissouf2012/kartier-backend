package com.kartier.infrastructure.persistence.adapter;

import com.kartier.domain.model.trustscore.BilanLitiges;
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

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Requête du bilan des litiges d'un prestataire (Trust Score, #9) sur PostgreSQL réel : mêmes cas que
 * {@code ComputeTrustScoreServiceTest}, qui les vérifie sur le faux en mémoire. Une prestation compte si un litige y est
 * tranché, ou si elle est terminée depuis la limite sans litige en cours ni tranché ; chaque litige tranché coûte
 * {@code 100 − part du prestataire} centièmes.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(BilanLitigesPersistenceAdapter.class)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class BilanLitigesPersistenceAdapterIT extends AvecPostgresReel {

    private static final LocalDateTime MAINTENANT = LocalDateTime.of(2026, 12, 21, 8, 0);
    private static final LocalDateTime LIMITE = MAINTENANT.minusDays(7);

    @Autowired
    private BilanLitigesPersistenceAdapter adapter;

    @Autowired
    private JdbcTemplate jdbc;

    private UUID client;
    private UUID prestataire;
    private UUID admin;

    @BeforeEach
    void donnees() {
        client = utilisateur("CLIENT");
        prestataire = utilisateur("PRESTATAIRE");
        admin = utilisateur("ADMIN");
    }

    @Test
    @DisplayName("prestations dont l'issue est connue et parts perdues, sans mélange avec un autre prestataire")
    void bilan() {
        for (int i = 0; i < 3; i++) {
            demande(prestataire, "TERMINEE", MAINTENANT.minusDays(8));
        }
        tranche(demande(prestataire, "TERMINEE", MAINTENANT.minusDays(8)), "CLIENT", 0);
        tranche(demande(prestataire, "EN_COURS", MAINTENANT.minusDays(20)), "PARTAGE", 40);
        retire(demande(prestataire, "TERMINEE", MAINTENANT.minusDays(8)), client);
        // Un litige retiré puis un litige tranché sur la même demande : une seule prestation.
        UUID deuxLitiges = demande(prestataire, "TERMINEE", MAINTENANT.minusDays(8));
        retire(deuxLitiges, client);
        jdbc.update("""
            INSERT INTO disputes (demande_id, auteur_id, role_auteur, motif, description, statut, ouvert_le,
                                  mediation_le, mediation_demandee_par, clos_le,
                                  en_faveur_de, part_prestataire_pourcent, motivation, decide_par)
            VALUES (?, ?, 'PRESTATAIRE', 'NON_PAIEMENT', 'Le client refuse de régler la facture.', 'RESOLVED', ?,
                    ?, 'DEFENDEUR', ?, 'PRESTATAIRE', 100, 'Paiement dû selon le devis accepté.', ?)
            """, deuxLitiges, prestataire, ts(MAINTENANT.minusDays(6)), ts(MAINTENANT.minusDays(5)),
            ts(MAINTENANT.minusDays(4)), admin);
        // Exclues : délai de signalement en cours, litige en cours, demandes ni acceptées ni terminées.
        demande(prestataire, "TERMINEE", MAINTENANT.minusDays(2));
        ouvert(demande(prestataire, "TERMINEE", MAINTENANT.minusDays(8)));
        ouvert(demande(prestataire, "EN_COURS", MAINTENANT.minusDays(8)));
        demande(prestataire, "ANNULEE", MAINTENANT.minusDays(30));
        demande(prestataire, "OUVERTE", MAINTENANT.minusDays(30));
        UUID autre = utilisateur("PRESTATAIRE");
        for (int i = 0; i < 4; i++) {
            tranche(demande(autre, "TERMINEE", MAINTENANT.minusDays(9)), "CLIENT", 0);
        }

        // 7 prestations : 3 propres, 1 perdue (100), 1 partagée à 40 % (60), 1 litige retiré, 1 gagnée après un retrait.
        assertThat(adapter.loadPourPrestataire(prestataire, LIMITE)).isEqualTo(new BilanLitiges(7, 160));
        assertThat(adapter.loadPourPrestataire(autre, LIMITE)).isEqualTo(new BilanLitiges(4, 400));
    }

    @Test
    @DisplayName("limite incluse, à la microseconde : close à la limite compte, une microseconde après non")
    void limite() {
        demande(prestataire, "TERMINEE", LIMITE);
        demande(prestataire, "TERMINEE", LIMITE.plusNanos(1_000));

        assertThat(adapter.loadPourPrestataire(prestataire, LIMITE)).isEqualTo(new BilanLitiges(1, 0));
        assertThat(adapter.loadPourPrestataire(prestataire, LIMITE.plusNanos(1_000))).isEqualTo(new BilanLitiges(2, 0));
    }

    @Test
    @DisplayName("aucune demande : 0 et 0")
    void sansDemande() {
        assertThat(adapter.loadPourPrestataire(UUID.randomUUID(), LIMITE)).isEqualTo(new BilanLitiges(0, 0));
    }

    private UUID demande(UUID prestataireId, String statut, LocalDateTime majLe) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
            INSERT INTO demandes (id, client_id, prestataire_id, categorie, titre, statut, created_at, updated_at)
            VALUES (?, ?, ?, 'PLOMBERIE', 'Chauffe-eau qui fuit', ?, ?, ?)
            """, id, client, prestataireId, statut, ts(majLe.minusDays(3)), ts(majLe));
        return id;
    }

    private void ouvert(UUID demande) {
        jdbc.update("""
            INSERT INTO disputes (demande_id, auteur_id, role_auteur, motif, description, statut, ouvert_le)
            VALUES (?, ?, 'CLIENT', 'PRESTATION_NON_CONFORME', 'Le chauffe-eau fuit toujours.', 'OPEN', ?)
            """, demande, client, ts(MAINTENANT.minusDays(6)));
    }

    private void retire(UUID demande, UUID auteur) {
        jdbc.update("""
            INSERT INTO disputes (demande_id, auteur_id, role_auteur, motif, description, statut, ouvert_le, clos_le)
            VALUES (?, ?, 'CLIENT', 'PRESTATION_NON_CONFORME', 'Le chauffe-eau fuit toujours.', 'CLOSED', ?, ?)
            """, demande, auteur, ts(MAINTENANT.minusDays(6)), ts(MAINTENANT.minusDays(6).plusHours(1)));
    }

    private void tranche(UUID demande, String enFaveurDe, int partPrestataire) {
        jdbc.update("""
            INSERT INTO disputes (demande_id, auteur_id, role_auteur, motif, description, statut, ouvert_le,
                                  mediation_le, mediation_demandee_par, clos_le,
                                  en_faveur_de, part_prestataire_pourcent, motivation, decide_par)
            VALUES (?, ?, 'CLIENT', 'PRESTATION_NON_CONFORME', 'Le chauffe-eau fuit toujours.', 'RESOLVED', ?,
                    ?, 'DEFENDEUR', ?, ?, ?, 'Décision motivée par les pièces du dossier.', ?)
            """, demande, client, ts(MAINTENANT.minusDays(6)), ts(MAINTENANT.minusDays(5)), ts(MAINTENANT.minusDays(4)),
            enFaveurDe, partPrestataire, admin);
    }

    private UUID utilisateur(String role) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO users (id, nom, email, password, role) VALUES (?, ?, ?, ?, ?)",
            id, "Utilisateur " + role, id + "@example.test", "!aucune-connexion", role);
        return id;
    }

    private static Timestamp ts(LocalDateTime t) {
        return Timestamp.valueOf(t);
    }
}
