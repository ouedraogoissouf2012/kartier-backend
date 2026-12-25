package com.kartier.infrastructure.persistence;

import com.kartier.support.AvecPostgresReel;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.jdbc.JdbcTest;
import org.springframework.core.env.Environment;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * V23 (#5) : la table {@code transactions} refuse tout séquestre incohérent, même écrit sans passer par le domaine
 * (défense en profondeur derrière {@code Sequestre}) ; une ligne valide de chaque statut est acceptée. Et les devis
 * acceptés avant V23 reçoivent leur séquestre, en attente de paiement.
 */
@JdbcTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class MigrationV23IT extends AvecPostgresReel {

    private static final LocalDateTime T = LocalDateTime.of(2026, 12, 20, 9, 0);

    @Autowired
    private JdbcTemplate conteneur;

    @Autowired
    private Environment environnement;

    @ParameterizedTest(name = "{0}")
    @MethodSource("statuts")
    @DisplayName("une ligne cohérente de chaque statut est acceptée")
    void lignesValides(String statut) {
        assertThatCode(() -> inserer(conteneur, ligne(conteneur, statut))).doesNotThrowAnyException();
    }

    static Stream<String> statuts() {
        return Stream.of("PENDING", "HELD", "CANCELLED", "RELEASED", "REFUNDED", "SPLIT");
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("alterations")
    @DisplayName("toute incohérence est refusée par la base")
    void incoherencesRefusees(String cas, String statut, Consumer<Map<String, Object>> alteration) {
        Map<String, Object> ligne = ligne(conteneur, statut);
        alteration.accept(ligne);

        assertThatThrownBy(() -> inserer(conteneur, ligne)).isInstanceOf(DataIntegrityViolationException.class);
    }

    static Stream<Arguments> alterations() {
        return Stream.of(
            cas("statut inconnu", "PENDING", l -> l.put("statut", "ESCROWED")),
            cas("montant nul", "PENDING", l -> l.put("montant_xof", 0L)),
            cas("en attente mais encaissé", "PENDING", l -> encaisse(l)),
            cas("détenu sans référence d'encaissement", "HELD", l -> l.put("reference_encaissement", null)),
            cas("détenu sans encaissement", "HELD", l -> {
                l.put("reference_encaissement", null);
                l.put("encaisse_le", null);
            }),
            cas("détenu mais clos", "HELD", l -> {
                l.put("motif_cloture", "CONFIRMATION_CLIENT");
                l.put("clos_le", Timestamp.valueOf(T.plusHours(2)));
            }),
            cas("détenu avec un ordre de règlement", "HELD", l -> l.put("reglement", "A_TRANSMETTRE")),
            cas("annulé pour un autre motif", "CANCELLED", l -> l.put("motif_cloture", "CONFIRMATION_CLIENT")),
            cas("annulé sans date", "CANCELLED", l -> l.put("clos_le", null)),
            cas("annulé avec une répartition", "CANCELLED", l -> {
                l.put("part_prestataire_xof", 0L);
                l.put("part_client_xof", 25_000L);
            }),
            cas("motif inconnu", "CANCELLED", l -> l.put("motif_cloture", "OUBLI")),
            cas("libéré en partie au client", "RELEASED", l -> {
                l.put("part_prestataire_xof", 24_999L);
                l.put("part_client_xof", 1L);
            }),
            cas("libéré sans répartition", "RELEASED", l -> {
                l.put("part_prestataire_xof", null);
                l.put("part_client_xof", null);
            }),
            cas("libéré sans ordre de règlement", "RELEASED", l -> l.put("reglement", null)),
            cas("libéré avec un litige sans décision de litige", "RELEASED", l -> l.put("litige_id", l.get("_litige"))),
            cas("libéré sans encaissement", "RELEASED", l -> {
                l.put("reference_encaissement", null);
                l.put("encaisse_le", null);
            }),
            cas("remboursé en partie au prestataire", "REFUNDED", l -> l.put("part_prestataire_xof", 1L)),
            cas("règlement transmis sans référence", "REFUNDED", l -> l.put("reference_reglement", null)),
            cas("règlement transmis sans date", "REFUNDED", l -> l.put("reglement_transmis_le", null)),
            cas("règlement inconnu", "REFUNDED", l -> l.put("reglement", "EXECUTE")),
            cas("règlement à transmettre avec une référence", "RELEASED", l -> l.put("reference_reglement", "FLW-REG-1")),
            cas("répartition de somme fausse", "SPLIT", l -> l.put("part_client_xof", 10_000L)),
            cas("répartition sans part au prestataire", "SPLIT", l -> {
                l.put("part_prestataire_xof", 0L);
                l.put("part_client_xof", 25_000L);
            }),
            cas("décision de litige sans litige", "SPLIT", l -> l.put("litige_id", null)),
            cas("encaissé avant d'être ouvert", "HELD", l -> l.put("encaisse_le", Timestamp.valueOf(T.minusSeconds(1)))),
            cas("transmis avant d'être réglé", "REFUNDED", l -> l.put("reglement_transmis_le", Timestamp.valueOf(T.plusHours(1)))));
    }

    @Test
    @DisplayName("un séquestre par demande et par devis, une référence d'encaissement par séquestre")
    void unicite() {
        Map<String, Object> premier = ligne(conteneur, "HELD");
        inserer(conteneur, premier);
        Map<String, Object> memeDemande = ligne(conteneur, "PENDING");
        memeDemande.put("demande_id", premier.get("demande_id"));
        Map<String, Object> memeDevis = ligne(conteneur, "PENDING");
        memeDevis.put("devis_id", premier.get("devis_id"));
        Map<String, Object> memeReference = ligne(conteneur, "HELD");
        memeReference.put("reference_encaissement", premier.get("reference_encaissement"));

        for (Map<String, Object> doublon : List.of(memeDemande, memeDevis, memeReference)) {
            assertThatThrownBy(() -> inserer(conteneur, doublon)).isInstanceOf(DataIntegrityViolationException.class);
        }
    }

    @Test
    @DisplayName("devis acceptés avant V23 : chacun reçoit son séquestre en attente de paiement, au montant et à la date d'acceptation")
    void repriseDesDevisAcceptes() {
        String base = "migration_v23_" + UUID.randomUUID().toString().replace("-", "");
        conteneur.execute("CREATE DATABASE " + base);
        try {
            String url = environnement.getRequiredProperty("spring.datasource.url");
            DriverManagerDataSource source = new DriverManagerDataSource(url.substring(0, url.lastIndexOf('/') + 1) + base,
                environnement.getRequiredProperty("spring.datasource.username"),
                environnement.getRequiredProperty("spring.datasource.password"));
            JdbcTemplate jdbc = new JdbcTemplate(source);
            migrerJusquA(source, "22");
            UUID client = utilisateur(jdbc, "CLIENT");
            UUID prestataire = utilisateur(jdbc, "PRESTATAIRE");
            UUID enCours = demande(jdbc, client, prestataire, "EN_COURS");
            UUID annulee = demande(jdbc, client, prestataire, "ANNULEE");
            UUID sansAccord = demande(jdbc, client, prestataire, "OUVERTE");
            UUID accepte = devis(jdbc, enCours, prestataire, 25_000, "ACCEPTE", T.plusHours(3));
            devis(jdbc, enCours, prestataire, 30_000, "REMPLACE", T.plusHours(1));
            UUID accepteSurAnnulee = devis(jdbc, annulee, prestataire, 8_000, "ACCEPTE", T.plusHours(4));
            devis(jdbc, sansAccord, prestataire, 5_000, "PROPOSE", null);
            devis(jdbc, sansAccord, prestataire, 6_000, "REFUSE", T.plusHours(2));

            migrerJusquA(source, "23");

            Map<UUID, Map<String, Object>> parDevis = jdbc.queryForList(
                    "SELECT devis_id, demande_id, client_id, prestataire_id, montant_xof, statut, cree_le, encaisse_le, "
                        + "clos_le, reglement FROM transactions").stream()
                .collect(Collectors.toMap(ligne -> (UUID) ligne.get("devis_id"), ligne -> ligne));
            assertThat(parDevis).containsOnlyKeys(accepte, accepteSurAnnulee);
            assertThat(parDevis.get(accepte))
                .containsEntry("demande_id", enCours)
                .containsEntry("client_id", client)
                .containsEntry("prestataire_id", prestataire)
                .containsEntry("montant_xof", 25_000L)
                .containsEntry("statut", "PENDING")
                .containsEntry("cree_le", Timestamp.valueOf(T.plusHours(3)))
                .containsEntry("encaisse_le", null)
                .containsEntry("clos_le", null)
                .containsEntry("reglement", null);
            assertThat(parDevis.get(accepteSurAnnulee))
                .containsEntry("montant_xof", 8_000L)
                .containsEntry("statut", "PENDING");
        } finally {
            conteneur.execute("DROP DATABASE IF EXISTS " + base + " WITH (FORCE)");
        }
    }

    // --- Données -----------------------------------------------------------------------------------------------

    private static Arguments cas(String nom, String statut, Consumer<Map<String, Object>> alteration) {
        return Arguments.of(nom, statut, alteration);
    }

    private static void encaisse(Map<String, Object> ligne) {
        ligne.put("reference_encaissement", "FLW-" + UUID.randomUUID());
        ligne.put("encaisse_le", Timestamp.valueOf(T.plusHours(1)));
    }

    /** Ligne cohérente au {@code statut} donné, sur une demande et un devis neufs ; {@code _litige} n'est pas une colonne. */
    private static Map<String, Object> ligne(JdbcTemplate jdbc, String statut) {
        UUID client = utilisateur(jdbc, "CLIENT");
        UUID prestataire = utilisateur(jdbc, "PRESTATAIRE");
        UUID demande = demande(jdbc, client, prestataire, "TERMINEE");
        Map<String, Object> ligne = new LinkedHashMap<>();
        ligne.put("id", UUID.randomUUID());
        ligne.put("demande_id", demande);
        ligne.put("devis_id", devis(jdbc, demande, prestataire, 25_000, "ACCEPTE", T));
        ligne.put("client_id", client);
        ligne.put("prestataire_id", prestataire);
        ligne.put("montant_xof", 25_000L);
        ligne.put("statut", statut);
        ligne.put("cree_le", Timestamp.valueOf(T));
        ligne.put("reference_encaissement", null);
        ligne.put("encaisse_le", null);
        ligne.put("motif_cloture", null);
        ligne.put("clos_le", null);
        ligne.put("part_prestataire_xof", null);
        ligne.put("part_client_xof", null);
        ligne.put("litige_id", null);
        ligne.put("reglement", null);
        ligne.put("reference_reglement", null);
        ligne.put("reglement_transmis_le", null);
        ligne.put("_litige", litigeTranche(jdbc, demande, client, prestataire));
        switch (statut) {
            case "PENDING" -> { }
            case "HELD" -> encaisse(ligne);
            case "CANCELLED" -> {
                ligne.put("motif_cloture", "DEMANDE_ANNULEE");
                ligne.put("clos_le", Timestamp.valueOf(T.plusHours(2)));
            }
            case "RELEASED" -> regle(ligne, "CONFIRMATION_CLIENT", 25_000, 0, null);
            case "REFUNDED" -> {
                regle(ligne, "DEMANDE_ANNULEE", 0, 25_000, null);
                ligne.put("reglement", "TRANSMIS");
                ligne.put("reference_reglement", "FLW-REG-" + UUID.randomUUID());
                ligne.put("reglement_transmis_le", Timestamp.valueOf(T.plusHours(3)));
            }
            case "SPLIT" -> regle(ligne, "DECISION_LITIGE", 10_000, 15_000, (UUID) ligne.get("_litige"));
            default -> throw new IllegalArgumentException(statut);
        }
        return ligne;
    }

    private static void regle(Map<String, Object> ligne, String motif, long partPrestataire, long partClient, UUID litige) {
        encaisse(ligne);
        ligne.put("motif_cloture", motif);
        ligne.put("clos_le", Timestamp.valueOf(T.plusHours(2)));
        ligne.put("part_prestataire_xof", partPrestataire);
        ligne.put("part_client_xof", partClient);
        ligne.put("litige_id", litige);
        ligne.put("reglement", "A_TRANSMETTRE");
    }

    private static void inserer(JdbcTemplate jdbc, Map<String, Object> ligne) {
        Map<String, Object> colonnes = new LinkedHashMap<>(ligne);
        colonnes.remove("_litige");
        String noms = String.join(", ", colonnes.keySet());
        String marques = colonnes.keySet().stream().map(nom -> "?").collect(Collectors.joining(", "));
        jdbc.update("INSERT INTO transactions (" + noms + ") VALUES (" + marques + ")", colonnes.values().toArray());
    }

    private static void migrerJusquA(DriverManagerDataSource source, String version) {
        Flyway.configure().dataSource(source).locations("classpath:db/migration").target(version).load().migrate();
    }

    private static UUID utilisateur(JdbcTemplate jdbc, String role) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO users (id, nom, email, password, role) VALUES (?, ?, ?, ?, ?)",
            id, "Utilisateur " + role, id + "@example.test", "!aucune-connexion", role);
        return id;
    }

    private static UUID demande(JdbcTemplate jdbc, UUID client, UUID prestataire, String statut) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO demandes (id, client_id, prestataire_id, categorie, titre, statut) VALUES (?, ?, ?, ?, ?, ?)",
            id, client, prestataire, "PLOMBERIE", "Fuite", statut);
        return id;
    }

    private static UUID devis(JdbcTemplate jdbc, UUID demande, UUID prestataire, long montant, String statut, LocalDateTime clotureLe) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO devis (id, demande_id, prestataire_id, montant_xof, description, statut, propose_le, expire_le, cloture_le) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
            id, demande, prestataire, montant, "Travaux", statut, Timestamp.valueOf(T.minusDays(1)),
            Timestamp.valueOf(T.plusDays(29)), clotureLe == null ? null : Timestamp.valueOf(clotureLe));
        return id;
    }

    /** Litige tranché sur la demande (partage), pour la clé étrangère {@code litige_id}. */
    private static UUID litigeTranche(JdbcTemplate jdbc, UUID demande, UUID client, UUID admin) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO disputes (id, demande_id, auteur_id, role_auteur, motif, description, statut, ouvert_le, "
                + "mediation_le, mediation_demandee_par, clos_le, en_faveur_de, part_prestataire_pourcent, motivation, decide_par) "
                + "VALUES (?, ?, ?, 'CLIENT', 'PRESTATION_NON_CONFORME', ?, 'RESOLVED', ?, ?, 'DEFENDEUR', ?, 'PARTAGE', 40, ?, ?)",
            id, demande, client, "Le chauffe-eau fuit toujours depuis l'intervention.", Timestamp.valueOf(T),
            Timestamp.valueOf(T.plusMinutes(10)), Timestamp.valueOf(T.plusMinutes(20)), "Torts partagés constatés.", admin);
        return id;
    }
}
