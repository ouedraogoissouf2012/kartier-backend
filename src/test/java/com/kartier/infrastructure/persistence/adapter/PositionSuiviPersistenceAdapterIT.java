package com.kartier.infrastructure.persistence.adapter;

import com.kartier.domain.model.PositionSuivi;
import com.kartier.domain.vo.GeoLocation;
import com.kartier.support.AvecPostgresReel;
import com.kartier.support.TransactionsConcurrentes;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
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
 * {@code PositionSuiviPersistenceAdapter} sur PostgreSQL réel, migrations Flyway jouées (V18 comprise). Ce qu'un faux
 * ne peut pas prouver : une seule ligne par demande même sous écritures concurrentes (upsert), la purge bornée à la
 * microseconde, les contraintes {@code CHECK} de la table (défense en profondeur derrière {@link GeoLocation}),
 * l'effacement de la position avec sa demande, et l'exigence d'une transaction pour écrire.
 *
 * <p>Chaque écriture passe dans sa propre transaction, comme depuis un use case.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(PositionSuiviPersistenceAdapter.class)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class PositionSuiviPersistenceAdapterIT extends AvecPostgresReel {

    private static final LocalDateTime T0 = LocalDateTime.of(2026, 12, 25, 9, 30, 15, 123_456_000);

    @Autowired
    private PositionSuiviPersistenceAdapter adapter;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private TransactionTemplate transaction;
    private UUID demande;

    @BeforeEach
    void donnees() {
        transaction = new TransactionTemplate(transactionManager);
        demande = demande();
    }

    @Test
    @DisplayName("enregistrer puis relire : position identique (coordonnées exactes, date à la microseconde)")
    void enregistrerPuisRelire() {
        PositionSuivi position = new PositionSuivi(demande, new GeoLocation(5.336412345678901, -4.026712345678901), T0);

        dansUneTransaction(() -> adapter.enregistrer(position));

        assertThat(adapter.findByDemandeId(demande)).contains(position);
        assertThat(adapter.findByDemandeId(UUID.randomUUID())).isEmpty();
    }

    @Test
    @DisplayName("une seule ligne par demande : la nouvelle position remplace la précédente, aucun historique de trajet")
    void remplacement() {
        dansUneTransaction(() -> adapter.enregistrer(position(demande, 5.30, -4.00, T0)));
        PositionSuivi derniere = position(demande, 5.31, -4.01, T0.plusSeconds(5));

        dansUneTransaction(() -> adapter.enregistrer(derniere));

        assertThat(adapter.findByDemandeId(demande)).contains(derniere);
        assertThat(lignes(demande)).isEqualTo(1);
    }

    @Test
    @DisplayName("concurrence réelle : deux premières positions simultanées donnent une seule ligne, sans erreur d'unicité")
    void upsertConcurrent() throws Exception {
        PositionSuivi seconde = position(demande, 5.32, -4.02, T0.plusSeconds(3));

        Throwable echec = new TransactionsConcurrentes(transaction, jdbc).jouer(
            () -> {
                adapter.enregistrer(position(demande, 5.31, -4.01, T0));
                return null;
            },
            () -> {
                adapter.enregistrer(seconde);
                return null;
            });

        assertThat(echec).isNull();
        assertThat(lignes(demande)).isEqualTo(1);
        assertThat(adapter.findByDemandeId(demande)).contains(seconde);
    }

    @Test
    @DisplayName("effacer : la position de la demande disparaît, celles des autres restent ; effacer deux fois ne lève rien")
    void effacer() {
        UUID autre = demande();
        dansUneTransaction(() -> adapter.enregistrer(position(demande, 5.30, -4.00, T0)));
        dansUneTransaction(() -> adapter.enregistrer(position(autre, 5.30, -4.00, T0)));

        dansUneTransaction(() -> adapter.effacer(demande));
        dansUneTransaction(() -> adapter.effacer(demande));

        assertThat(adapter.findByDemandeId(demande)).isEmpty();
        assertThat(adapter.findByDemandeId(autre)).isPresent();
    }

    @Test
    @DisplayName("purge : efface les positions reçues jusqu'à la limite incluse, à la microseconde près, et dit combien")
    void purge() {
        // Dates de 1990 : aucune autre classe de test n'écrit si loin dans le passé, le compte est donc exact.
        LocalDateTime limite = LocalDateTime.of(1990, 1, 1, 12, 0, 0, 500_000);
        UUID aLaLimite = demande();
        UUID avant = demande();
        UUID apres = demande();
        dansUneTransaction(() -> adapter.enregistrer(position(aLaLimite, 5.3, -4.0, limite)));
        dansUneTransaction(() -> adapter.enregistrer(position(avant, 5.3, -4.0, limite.minusDays(1))));
        dansUneTransaction(() -> adapter.enregistrer(position(apres, 5.3, -4.0, limite.plusNanos(1_000))));

        int effacees = dansUneTransaction(() -> adapter.effacerRecuesJusquA(limite));

        assertThat(effacees).isEqualTo(2);
        assertThat(adapter.findByDemandeId(aLaLimite)).isEmpty();
        assertThat(adapter.findByDemandeId(avant)).isEmpty();
        assertThat(adapter.findByDemandeId(apres)).isPresent();
    }

    @Test
    @DisplayName("les écritures exigent la transaction du use case")
    void ecrituresSousTransaction() {
        PositionSuivi position = position(demande, 5.3, -4.0, T0);

        assertThatThrownBy(() -> adapter.enregistrer(position)).isInstanceOf(IllegalTransactionStateException.class);
        assertThatThrownBy(() -> adapter.effacer(demande)).isInstanceOf(IllegalTransactionStateException.class);
        assertThatThrownBy(() -> adapter.effacerRecuesJusquA(T0)).isInstanceOf(IllegalTransactionStateException.class);
        assertThat(lignes(demande)).isZero();
    }

    @ParameterizedTest(name = "latitude {0}, longitude {1}")
    @CsvSource({
        "90.5, 0",
        "-90.5, 0",
        "0, 180.5",
        "0, -180.5",
        "NaN, 0",
        "0, Infinity",
    })
    @DisplayName("la base refuse elle aussi une position hors bornes ou non finie (contraintes CHECK de V18)")
    void contraintesDeLaBase(String latitude, String longitude) {
        assertThatThrownBy(() -> jdbc.update(
            "INSERT INTO positions_suivi (demande_id, latitude, longitude, recue_le) "
                + "VALUES (?, CAST(? AS DOUBLE PRECISION), CAST(? AS DOUBLE PRECISION), ?)",
            demande, latitude, longitude, T0))
            .isInstanceOf(DataIntegrityViolationException.class);
        assertThat(lignes(demande)).isZero();
    }

    @Test
    @DisplayName("une position n'existe pas sans sa demande, et disparaît avec elle")
    void suitSaDemande() {
        assertThatThrownBy(() -> dansUneTransaction(() -> adapter.enregistrer(position(UUID.randomUUID(), 5.3, -4.0, T0))))
            .isInstanceOf(DataIntegrityViolationException.class);

        dansUneTransaction(() -> adapter.enregistrer(position(demande, 5.3, -4.0, T0)));
        jdbc.update("DELETE FROM demandes WHERE id = ?", demande);

        assertThat(lignes(demande)).isZero();
    }

    private <T> T dansUneTransaction(Supplier<T> ecriture) {
        return transaction.execute(statut -> ecriture.get());
    }

    private void dansUneTransaction(Runnable ecriture) {
        transaction.executeWithoutResult(statut -> ecriture.run());
    }

    private int lignes(UUID demandeId) {
        Integer nombre = jdbc.queryForObject("SELECT count(*) FROM positions_suivi WHERE demande_id = ?", Integer.class, demandeId);
        return nombre == null ? 0 : nombre;
    }

    private static PositionSuivi position(UUID demandeId, double latitude, double longitude, LocalDateTime recueLe) {
        return new PositionSuivi(demandeId, new GeoLocation(latitude, longitude), recueLe);
    }

    private UUID demande() {
        UUID client = utilisateur("CLIENT");
        UUID prestataire = utilisateur("PRESTATAIRE");
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO demandes (id, client_id, prestataire_id, categorie, titre, statut) VALUES (?, ?, ?, ?, ?, ?)",
            id, client, prestataire, "PLOMBERIE", "Fuite sous l'évier", "EN_COURS");
        return id;
    }

    private UUID utilisateur(String role) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO users (id, nom, email, password, role) VALUES (?, ?, ?, ?, ?)",
            id, "Utilisateur " + role, id + "@example.test", "!aucune-connexion", role);
        return id;
    }
}
