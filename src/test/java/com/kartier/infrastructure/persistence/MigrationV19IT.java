package com.kartier.infrastructure.persistence;

import com.kartier.support.AvecPostgresReel;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.jdbc.JdbcTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * V19 (#9) : la table {@code disputes} refuse tout litige incohérent, même écrit sans passer par le domaine (défense en
 * profondeur derrière {@code Litige} et {@code DecisionLitige}). Une ligne valide de chaque statut est acceptée ; chaque
 * altération ci-dessous viole une contrainte.
 */
@JdbcTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class MigrationV19IT extends AvecPostgresReel {

    private static final LocalDateTime T = LocalDateTime.of(2026, 12, 20, 9, 0);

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

    @ParameterizedTest(name = "{0}")
    @MethodSource("statuts")
    @DisplayName("une ligne cohérente de chaque statut est acceptée")
    void lignesValides(String statut) {
        assertThatCode(() -> inserer(ligne(statut))).doesNotThrowAnyException();
    }

    static Stream<String> statuts() {
        return Stream.of("OPEN", "MEDIATION", "ARBITRATION", "RESOLVED", "CLOSED");
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("alterations")
    @DisplayName("toute incohérence est refusée par la base")
    void incoherencesRefusees(String cas, String statut, Consumer<Map<String, Object>> alteration) {
        Map<String, Object> ligne = ligne(statut);
        alteration.accept(ligne);

        assertThatThrownBy(() -> inserer(ligne)).isInstanceOf(DataIntegrityViolationException.class);
    }

    static Stream<Arguments> alterations() {
        return Stream.of(
            cas("statut inconnu", "OPEN", l -> l.put("statut", "PENDING")),
            cas("rôle de l'auteur inconnu", "OPEN", l -> l.put("role_auteur", "ADMIN")),
            cas("motif inconnu", "OPEN", l -> l.put("motif", "AUTRE_CHOSE")),
            cas("description de plus de 1000 caractères", "OPEN", l -> l.put("description", "x".repeat(1001))),
            cas("signalement avec une date de médiation", "OPEN", l -> {
                l.put("mediation_le", ts(T.plusHours(1)));
                l.put("mediation_demandee_par", "DEFENDEUR");
            }),
            cas("signalement clos", "OPEN", l -> l.put("clos_le", ts(T.plusHours(1)))),
            cas("médiation sans date", "MEDIATION", l -> l.put("mediation_le", null)),
            cas("médiation sans auteur de la demande", "MEDIATION", l -> l.put("mediation_demandee_par", null)),
            cas("médiation demandée par un administrateur", "MEDIATION", l -> l.put("mediation_demandee_par", "ADMINISTRATEUR")),
            cas("médiation avant l'ouverture", "MEDIATION", l -> l.put("mediation_le", ts(T.minusSeconds(1)))),
            cas("médiation avec une date d'arbitrage", "MEDIATION", l -> {
                l.put("arbitrage_le", ts(T.plusDays(4)));
                l.put("arbitrage_demande_par", "AUTEUR");
            }),
            cas("arbitrage sans médiation", "ARBITRATION", l -> {
                l.put("mediation_le", null);
                l.put("mediation_demandee_par", null);
            }),
            cas("arbitrage avant la médiation", "ARBITRATION", l -> l.put("arbitrage_le", ts(T))),
            cas("arbitrage sans auteur de la demande", "ARBITRATION", l -> l.put("arbitrage_demande_par", null)),
            cas("décision sur un litige en cours", "ARBITRATION", l -> decision(l, "CLIENT", 0)),
            cas("litige tranché sans décision", "RESOLVED", l -> {
                l.put("en_faveur_de", null);
                l.put("part_prestataire_pourcent", null);
                l.put("motivation", null);
                l.put("decide_par", null);
            }),
            cas("décision sans motivation", "RESOLVED", l -> l.put("motivation", null)),
            cas("décision sans administrateur", "RESOLVED", l -> l.put("decide_par", null)),
            cas("litige tranché sans date de clôture", "RESOLVED", l -> l.put("clos_le", null)),
            cas("litige tranché sans médiation préalable", "RESOLVED", l -> {
                l.put("mediation_le", null);
                l.put("mediation_demandee_par", null);
            }),
            cas("décision en faveur du client avec une part au prestataire", "RESOLVED", l -> decision(l, "CLIENT", 10)),
            cas("décision en faveur du prestataire sans tout lui donner", "RESOLVED", l -> decision(l, "PRESTATAIRE", 90)),
            cas("partage à 0 %", "RESOLVED", l -> decision(l, "PARTAGE", 0)),
            cas("partage à 100 %", "RESOLVED", l -> decision(l, "PARTAGE", 100)),
            cas("bénéficiaire inconnu", "RESOLVED", l -> decision(l, "PERSONNE", 50)),
            cas("clôture avant la dernière étape", "RESOLVED", l -> l.put("clos_le", ts(T))),
            cas("retrait après la saisie du médiateur", "CLOSED", l -> {
                l.put("mediation_le", ts(T.plusHours(1)));
                l.put("mediation_demandee_par", "DEFENDEUR");
            }),
            cas("retrait sans date", "CLOSED", l -> l.put("clos_le", null)),
            cas("retrait avec une décision", "CLOSED", l -> decision(l, "CLIENT", 0)),
            cas("demande inexistante", "OPEN", l -> l.put("demande_id", UUID.randomUUID())));
    }

    @Test
    @DisplayName("un seul litige non retiré par demande, et un seul litige par auteur et par demande")
    void unicites() {
        Map<String, Object> retire = ligne("CLOSED");
        inserer(retire);
        UUID demande = (UUID) retire.get("demande_id");

        Map<String, Object> memeAuteur = ligne("OPEN");
        memeAuteur.put("demande_id", demande);
        assertThatThrownBy(() -> inserer(memeAuteur)).isInstanceOf(DataIntegrityViolationException.class);

        Map<String, Object> autreAuteur = ligne("RESOLVED");
        autreAuteur.put("demande_id", demande);
        autreAuteur.put("auteur_id", prestataire);
        autreAuteur.put("role_auteur", "PRESTATAIRE");
        autreAuteur.put("motif", "NON_PAIEMENT");
        inserer(autreAuteur);

        Map<String, Object> troisieme = ligne("OPEN");
        troisieme.put("demande_id", demande);
        troisieme.put("auteur_id", admin);
        assertThatThrownBy(() -> inserer(troisieme)).isInstanceOf(DataIntegrityViolationException.class);

        assertThat(jdbc.queryForObject("SELECT count(*) FROM disputes WHERE demande_id = ?", Integer.class, demande))
            .isEqualTo(2);
    }

    @Test
    @DisplayName("un compte qui a ouvert ou tranché un litige ne peut pas être supprimé")
    void suppressionsRefusees() {
        Map<String, Object> tranche = ligne("RESOLVED");
        inserer(tranche);

        assertThatThrownBy(() -> jdbc.update("DELETE FROM users WHERE id = ?", admin))
            .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update("DELETE FROM users WHERE id = ?", client))
            .isInstanceOf(DataIntegrityViolationException.class);
    }

    /** Ligne cohérente au statut donné, sur une demande neuve du client, prise par le prestataire. */
    private Map<String, Object> ligne(String statut) {
        Map<String, Object> l = new LinkedHashMap<>();
        l.put("id", UUID.randomUUID());
        l.put("demande_id", demande());
        l.put("auteur_id", client);
        l.put("role_auteur", "CLIENT");
        l.put("motif", "PRESTATION_NON_CONFORME");
        l.put("description", "Le chauffe-eau fuit toujours depuis l'intervention.");
        l.put("statut", statut);
        l.put("ouvert_le", ts(T));
        l.put("mediation_le", null);
        l.put("mediation_demandee_par", null);
        l.put("arbitrage_le", null);
        l.put("arbitrage_demande_par", null);
        l.put("clos_le", null);
        l.put("en_faveur_de", null);
        l.put("part_prestataire_pourcent", null);
        l.put("motivation", null);
        l.put("decide_par", null);
        switch (statut) {
            case "MEDIATION" -> mediation(l);
            case "ARBITRATION" -> {
                mediation(l);
                l.put("arbitrage_le", ts(T.plusDays(4)));
                l.put("arbitrage_demande_par", "AUTEUR");
            }
            case "RESOLVED" -> {
                mediation(l);
                l.put("clos_le", ts(T.plusDays(2)));
                decision(l, "PARTAGE", 40);
            }
            case "CLOSED" -> l.put("clos_le", ts(T.plusHours(2)));
            default -> { }
        }
        return l;
    }

    private static void mediation(Map<String, Object> l) {
        l.put("mediation_le", ts(T.plusHours(1)));
        l.put("mediation_demandee_par", "DEFENDEUR");
    }

    /** Colonnes de décision ; l'administrateur est celui du test, substitué à l'insertion. */
    private static void decision(Map<String, Object> l, String enFaveurDe, int part) {
        l.put("en_faveur_de", enFaveurDe);
        l.put("part_prestataire_pourcent", part);
        l.put("motivation", "Motivation de la décision, assez longue.");
        l.put("decide_par", ADMIN_DE_LA_LIGNE);
    }

    private static final UUID ADMIN_DE_LA_LIGNE = new UUID(0, 0);

    private void inserer(Map<String, Object> ligne) {
        if (ADMIN_DE_LA_LIGNE.equals(ligne.get("decide_par"))) {
            ligne.put("decide_par", admin);
        }
        String colonnes = String.join(", ", ligne.keySet());
        String valeurs = ligne.keySet().stream().map(c -> "?").collect(Collectors.joining(", "));
        jdbc.update("INSERT INTO disputes (" + colonnes + ") VALUES (" + valeurs + ")", ligne.values().toArray());
    }

    private static Arguments cas(String nom, String statut, Consumer<Map<String, Object>> alteration) {
        return Arguments.of(nom, statut, alteration);
    }

    private static Timestamp ts(LocalDateTime t) {
        return Timestamp.valueOf(t);
    }

    private UUID utilisateur(String role) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO users (id, nom, email, password, role) VALUES (?, ?, ?, ?, ?)",
            id, "Utilisateur " + role, id + "@example.test", "!aucune-connexion", role);
        return id;
    }

    private UUID demande() {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO demandes (id, client_id, prestataire_id, categorie, titre, statut) VALUES (?, ?, ?, ?, ?, ?)",
            id, client, prestataire, "PLOMBERIE", "Chauffe-eau qui fuit", "EN_COURS");
        return id;
    }
}
