package com.kartier.infrastructure.persistence.adapter;

import com.kartier.domain.model.CategorieService;
import com.kartier.domain.model.heatmap.ActiviteQuartier;
import com.kartier.domain.model.heatmap.ActiviteQuartiers;
import com.kartier.domain.model.heatmap.DemandesHorsCarte;
import com.kartier.domain.model.heatmap.RepartitionNotes;
import com.kartier.infrastructure.persistence.repository.HeatmapJpaRepository;
import com.kartier.support.AvecPostgresReel;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.jpa.repository.Query;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.sql.ResultSet;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static com.kartier.domain.model.CategorieService.CUISINE;
import static com.kartier.domain.model.CategorieService.MENAGE;
import static com.kartier.domain.model.CategorieService.PLOMBERIE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.entry;

/**
 * Requête de la heatmap (#15) sur PostgreSQL réel :
 * <ul>
 *   <li>demandes de tous statuts créées dans [début, fin] (bornes incluses, à la microseconde), par catégorie ;</li>
 *   <li>rattachées à un quartier par la règle du surge pricing (#14, fonction {@code quartier_de_rattachement} de V22),
 *       vérifiée ici contre la requête du surge sur les mêmes données ;</li>
 *   <li>sans coordonnées ou hors de toute zone : comptées à part, jamais sur un quartier ;</li>
 *   <li>notes des clients sur le prestataire, révélées dans [début, fin], sur les demandes rattachées au quartier ;</li>
 *   <li>tous les quartiers du référentiel, même sans activité.</li>
 * </ul>
 *
 * <p>La base est partagée par tous les {@code *IT} et rien n'y est effacé. Chaque test pose ses quartiers dans une zone
 * vierge (65° N, 3° de longitude d'écart d'un test à l'autre, soit environ 140 km) et ses dates dans une fenêtre qui
 * lui est propre (à partir de 2040, 60 jours d'écart) : aucune donnée d'un autre test n'entre dans ses comptes, y compris
 * les demandes hors carte. Seuls les quartiers des autres tests apparaissent (sans activité) : chaque test ne lit que
 * les siens.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({ActiviteQuartiersPersistenceAdapter.class, TensionQuartierPersistenceAdapter.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class ActiviteQuartiersPersistenceAdapterIT extends AvecPostgresReel {

    private static final AtomicInteger ESSAIS = new AtomicInteger();
    private static final double KM_PAR_DEGRE = 111.195;
    private static final double LATITUDE_BASE = 65.0;

    @Autowired
    private ActiviteQuartiersPersistenceAdapter adapter;

    @Autowired
    private TensionQuartierPersistenceAdapter surge;

    @Autowired
    private JdbcTemplate jdbc;

    private double longitudeBase;
    private LocalDateTime fin;
    private LocalDateTime debut;
    private LocalDateTime dedans;
    private UUID client;
    private UUID prestataire;

    @BeforeEach
    void zoneEtFenetreVierges() {
        int essai = ESSAIS.getAndIncrement();
        longitudeBase = -170.0 + 3.0 * essai;
        fin = LocalDateTime.of(2040, 1, 1, 10, 0, 0, 123_456_000).plusDays(60L * essai);
        debut = fin.minusDays(7);
        dedans = fin.minusHours(1);
        client = utilisateur("CLIENT");
        prestataire = utilisateur("PRESTATAIRE");
    }

    @Test
    @DisplayName("tous les statuts comptent, par catégorie ; un quartier sans demande figure avec zéro")
    void tousLesStatutsParCategorie() {
        UUID angre = quartier("Angré", 0, 0, 2.0);
        UUID riviera = quartier("Riviera", 0, 20, 2.0);
        demande(0, 0, "OUVERTE", PLOMBERIE, dedans);
        demande(0.5, 0, "EN_COURS", PLOMBERIE, dedans);
        demande(0, 0.5, "ANNULEE", PLOMBERIE, dedans);
        demande(0, -0.5, "TERMINEE", MENAGE, dedans);

        Map<UUID, ActiviteQuartier> activite = parQuartier(adapter.loadEntre(debut, fin));

        assertThat(activite.get(angre).demandesParCategorie()).containsOnly(entry(PLOMBERIE, 3L), entry(MENAGE, 1L));
        assertThat(activite.get(angre).quartier().nom()).isEqualTo("Angré");
        assertThat(activite.get(angre).quartier().ville()).isEqualTo("Ville de test");
        assertThat(activite.get(angre).quartier().rayonKm()).isEqualTo(2.0);
        assertThat(activite.get(angre).quartier().centre().latitude()).isEqualTo(latitude(0));
        assertThat(activite.get(angre).quartier().centre().longitude()).isEqualTo(longitude(0));
        assertThat(activite.get(riviera).demandesParCategorie()).isEmpty();
        assertThat(activite.get(riviera).notes()).isEqualTo(RepartitionNotes.AUCUNE);
    }

    @Test
    @DisplayName("fenêtre [début, fin] bornes incluses, à la microseconde près")
    void bornesDeLaFenetre() {
        UUID angre = quartier("Angré", 0, 0, 2.0);
        demande(0, 0, "OUVERTE", PLOMBERIE, debut);
        demande(0, 0, "TERMINEE", PLOMBERIE, fin);
        demande(0, 0, "OUVERTE", PLOMBERIE, debut.minusNanos(1_000));
        demande(0, 0, "OUVERTE", PLOMBERIE, fin.plusNanos(1_000));
        demande(0, 0, "OUVERTE", PLOMBERIE, debut.minusDays(30));

        assertThat(demandes(adapter.loadEntre(debut, fin), angre)).isEqualTo(2);
        assertThat(demandes(adapter.loadEntre(debut.minusNanos(1_000), fin.plusNanos(1_000)), angre)).isEqualTo(4);
    }

    @Test
    @DisplayName("sans latitude ou sans longitude, ou hors de toute zone : comptées à part, sur aucun quartier")
    void horsCarte() {
        UUID angre = quartier("Angré", 0, 0, 2.0);
        demande(0, 0, "OUVERTE", MENAGE, dedans);
        demandeSansCoordonnees(true, false, PLOMBERIE);
        demandeSansCoordonnees(false, true, MENAGE);
        demandeSansCoordonnees(false, false, MENAGE);
        demande(0, 5, "OUVERTE", CUISINE, dedans);
        demande(0, -5, "ANNULEE", MENAGE, dedans);

        ActiviteQuartiers activite = adapter.loadEntre(debut, fin);

        assertThat(activite.horsCarte()).isEqualTo(new DemandesHorsCarte(3, 2));
        assertThat(parQuartier(activite).get(angre).demandesParCategorie()).containsOnly(entry(MENAGE, 1L));
    }

    @Test
    @DisplayName("rattachement : exactement le quartier du surge pricing (#14), pour chaque quartier et sur la même géométrie")
    void rattachementCommeLeSurge() {
        UUID ouest = quartier("Ouest", 0, 0, 2.0);
        UUID est = quartier("Est", 0, 3, 2.0);
        UUID large = quartier("Large", 0, 10, 2.5);
        UUID etroit = quartier("Étroit", 0, 12, 0.5);
        String suite = UUID.randomUUID().toString().substring(1);
        // « 0… » précède « f… » pour PostgreSQL (octets non signés) ; UUID.compareTo, qui compare des long signés, dirait l'inverse.
        UUID jumeauPetit = UUID.fromString("0" + suite);
        UUID jumeauGrand = UUID.fromString("f" + suite);
        quartier(jumeauGrand, "Jumeau B", 0, 20, 2.0);
        quartier(jumeauPetit, "Jumeau A", 0, 20, 2.0);
        UUID petitRayon = quartier("Petit rayon", 0, 30, 1.0);

        // Deux zones : au centre le plus proche.
        demande(0, 1.4, "OUVERTE", PLOMBERIE, dedans);
        demande(0, 1.6, "OUVERTE", PLOMBERIE, dedans);
        demande(0, 1.6, "OUVERTE", MENAGE, dedans);
        // Un centre plus proche dont la zone ne contient pas la demande ne la prend pas.
        demande(0, 11.2, "OUVERTE", PLOMBERIE, dedans);
        // Égalité de distance : au plus petit identifiant.
        demande(0, 20, "OUVERTE", PLOMBERIE, dedans);
        demande(0, 20.5, "OUVERTE", CUISINE, dedans);
        // Rayon propre au quartier : 0,9 km dedans, 1,1 km dehors.
        demande(0.9, 30, "OUVERTE", PLOMBERIE, dedans);
        demande(1.1, 30, "OUVERTE", PLOMBERIE, dedans);
        // Hors de toute zone, même loin du plus proche.
        demande(0, 40, "OUVERTE", PLOMBERIE, dedans);

        LocalDateTime debutSurge = fin.minusHours(24);
        ActiviteQuartiers activite = adapter.loadEntre(debutSurge, fin);
        Map<UUID, Long> carte = new LinkedHashMap<>();
        for (UUID quartier : List.of(ouest, est, large, etroit, jumeauPetit, jumeauGrand, petitRayon)) {
            carte.put(quartier, demandes(activite, quartier));
        }

        assertThat(carte).containsExactly(
            entry(ouest, 1L), entry(est, 2L), entry(large, 1L), entry(etroit, 0L),
            entry(jumeauPetit, 2L), entry(jumeauGrand, 0L), entry(petitRayon, 1L));
        assertThat(activite.horsCarte()).isEqualTo(new DemandesHorsCarte(0, 2));
        // La carte et le surge comptent les mêmes demandes ouvertes de la même fenêtre, quartier par quartier.
        carte.forEach((quartier, demandes) ->
            assertThat(surge.loadPour(quartier, debutSurge, fin).orElseThrow().demandesOuvertes())
                .as("surge du quartier %s", quartier)
                .isEqualTo(demandes));
    }

    @Test
    @DisplayName("grand rayon : 19,5 km au nord, au sud ou à l'est du centre d'un quartier de 20 km lui reviennent, 20,5 km non "
        + "(la bande de latitude de V22 suit le plus grand rayon) ; comme le surge")
    void grandRayon() {
        UUID grand = quartier("Grand", 0, 0, 20.0);
        UUID petit = quartier("Petit", 0, 60, 0.5);
        demande(19.5, 0, "OUVERTE", PLOMBERIE, dedans);
        demande(-19.5, 0, "OUVERTE", PLOMBERIE, dedans);
        demande(0, 19.5, "OUVERTE", PLOMBERIE, dedans);
        demande(20.5, 0, "OUVERTE", PLOMBERIE, dedans);
        demande(0, 60, "OUVERTE", MENAGE, dedans);

        LocalDateTime debutSurge = fin.minusHours(24);
        ActiviteQuartiers activite = adapter.loadEntre(debutSurge, fin);

        assertThat(demandes(activite, grand)).isEqualTo(3);
        assertThat(demandes(activite, petit)).isEqualTo(1);
        assertThat(activite.horsCarte()).isEqualTo(new DemandesHorsCarte(0, 1));
        assertThat(surge.loadPour(grand, debutSurge, fin).orElseThrow().demandesOuvertes()).isEqualTo(3);
        assertThat(surge.loadPour(petit, debutSurge, fin).orElseThrow().demandesOuvertes()).isEqualTo(1);
    }

    @Test
    @DisplayName("notes : celles des clients, révélées dans [début, fin] bornes incluses, sur les demandes rattachées au quartier")
    void notesRevelees() {
        UUID angre = quartier("Angré", 0, 0, 2.0);
        UUID riviera = quartier("Riviera", 0, 20, 2.0);
        LocalDateTime longtempsAvant = debut.minusDays(200);
        // Une demande ancienne, notée dans la fenêtre : sa note compte, la demande non (créée hors fenêtre).
        noteDuClient(demande(0, 0, "TERMINEE", PLOMBERIE, longtempsAvant), 1, dedans);
        noteDuClient(demande(0, 0.1, "TERMINEE", PLOMBERIE, longtempsAvant), 2, dedans);
        noteDuClient(demande(0, 0.2, "TERMINEE", PLOMBERIE, longtempsAvant), 3, dedans);
        noteDuClient(demande(0, 0.3, "TERMINEE", PLOMBERIE, longtempsAvant), 4, debut);
        noteDuClient(demande(0, 0.4, "TERMINEE", PLOMBERIE, longtempsAvant), 5, fin);
        noteDuClient(demande(0, 0.5, "TERMINEE", PLOMBERIE, longtempsAvant), 5, dedans);
        // Pas encore révélée à la fin de la fenêtre, ou révélée avant son début : ne compte pas.
        noteDuClient(demande(0, 0.6, "TERMINEE", PLOMBERIE, longtempsAvant), 1, fin.plusNanos(1_000));
        noteDuClient(demande(0, 0.7, "TERMINEE", PLOMBERIE, longtempsAvant), 1, debut.minusNanos(1_000));
        // La note du prestataire sur le client ne mesure pas la satisfaction du client.
        UUID notee = demande(0, 0.8, "TERMINEE", PLOMBERIE, longtempsAvant);
        evaluation(notee, prestataire, client, 1, dedans);
        // Hors de toute zone : sur aucun quartier.
        noteDuClient(demande(0, 10, "TERMINEE", PLOMBERIE, longtempsAvant), 1, dedans);
        // Riviera a ses propres notes.
        noteDuClient(demande(0, 20, "TERMINEE", PLOMBERIE, dedans), 4, dedans);

        Map<UUID, ActiviteQuartier> activite = parQuartier(adapter.loadEntre(debut, fin));

        assertThat(activite.get(angre).notes()).isEqualTo(new RepartitionNotes(1, 1, 1, 1, 2));
        assertThat(activite.get(angre).demandesParCategorie()).isEmpty();
        assertThat(activite.get(riviera).notes()).isEqualTo(new RepartitionNotes(0, 0, 0, 1, 0));
        assertThat(activite.get(riviera).demandesParCategorie()).containsOnly(entry(PLOMBERIE, 1L));
    }

    @Test
    @DisplayName("plan d'exécution : fenêtre lue par les index de V22 (création, révélation), rattachement inséré dans la requête "
        + "et servi par l'index des quartiers par latitude")
    void indexDeLaFenetre() throws Exception {
        String requete = HeatmapJpaRepository.class
            .getMethod("releverEntre", LocalDateTime.class, LocalDateTime.class)
            .getAnnotation(Query.class).value()
            .replace(":debut", "TIMESTAMP '" + Timestamp.valueOf(debut) + "'")
            .replace(":fin", "TIMESTAMP '" + Timestamp.valueOf(fin) + "'");

        List<String> plan = jdbc.execute((ConnectionCallback<List<String>>) connexion -> {
            try (Statement instruction = connexion.createStatement()) {
                // Base de test presque vide : sans cette consigne, un parcours séquentiel est moins cher et l'on ne
                // vérifierait rien. Elle montre que la requête PEUT être servie par les index (prédicats utilisables).
                instruction.execute("SET enable_seqscan = off");
                try (ResultSet lignes = instruction.executeQuery("EXPLAIN " + requete)) {
                    List<String> texte = new ArrayList<>();
                    while (lignes.next()) {
                        texte.add(lignes.getString(1));
                    }
                    return texte;
                } finally {
                    instruction.execute("RESET enable_seqscan");
                }
            }
        });

        // L'index des quartiers n'apparaît que si la fonction de rattachement est insérée dans la requête (« inlining ») :
        // appelée ligne à ligne, elle resterait opaque au plan.
        assertThat(String.join("\n", plan))
            .contains("idx_demandes_par_date")
            .contains("idx_evaluations_par_revelation")
            .contains("idx_quartiers_par_latitude");
    }

    private static Map<UUID, ActiviteQuartier> parQuartier(ActiviteQuartiers activite) {
        Map<UUID, ActiviteQuartier> parQuartier = new LinkedHashMap<>();
        activite.quartiers().forEach(quartier -> parQuartier.put(quartier.quartier().id(), quartier));
        return parQuartier;
    }

    private static long demandes(ActiviteQuartiers activite, UUID quartier) {
        return parQuartier(activite).get(quartier).demandesParCategorie().values().stream().mapToLong(Long::longValue).sum();
    }

    /** Quartier centré à {@code kmNord}, {@code kmEst} de la base de ce test. */
    private UUID quartier(String nom, double kmNord, double kmEst, double rayonKm) {
        UUID id = UUID.randomUUID();
        quartier(id, nom, kmNord, kmEst, rayonKm);
        return id;
    }

    private void quartier(UUID id, String nom, double kmNord, double kmEst, double rayonKm) {
        jdbc.update("INSERT INTO quartiers (id, nom, ville, latitude, longitude, rayon_km) VALUES (?, ?, ?, ?, ?, ?)",
            id, nom, "Ville de test", latitude(kmNord), longitude(kmEst), rayonKm);
    }

    private UUID demande(double kmNord, double kmEst, String statut, CategorieService categorie, LocalDateTime creeeLe) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
            INSERT INTO demandes (id, client_id, prestataire_id, categorie, titre, latitude, longitude, statut, created_at, updated_at)
            VALUES (?, ?, ?, ?, 'Intervention', ?, ?, ?, ?, ?)
            """, id, client, prestataire, categorie.name(), latitude(kmNord), longitude(kmEst), statut, ts(creeeLe), ts(creeeLe));
        return id;
    }

    private void demandeSansCoordonnees(boolean avecLatitude, boolean avecLongitude, CategorieService categorie) {
        jdbc.update("""
            INSERT INTO demandes (id, client_id, categorie, titre, latitude, longitude, statut, created_at, updated_at)
            VALUES (?, ?, ?, 'Intervention', ?, ?, 'OUVERTE', ?, ?)
            """, UUID.randomUUID(), client, categorie.name(), avecLatitude ? latitude(0) : null,
            avecLongitude ? longitude(0) : null, ts(dedans), ts(dedans));
    }

    private void noteDuClient(UUID demande, int note, LocalDateTime reveleeLe) {
        evaluation(demande, client, prestataire, note, reveleeLe);
    }

    private void evaluation(UUID demande, UUID evaluateur, UUID evalue, int note, LocalDateTime reveleeLe) {
        jdbc.update("INSERT INTO evaluations (demande_id, evaluateur_id, evalue_id, note, created_at, revealed_at) "
                + "VALUES (?, ?, ?, ?, ?, ?)",
            demande, evaluateur, evalue, note, ts(reveleeLe.minusHours(1)), ts(reveleeLe));
    }

    private UUID utilisateur(String role) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO users (id, nom, email, password, role) VALUES (?, ?, ?, ?, ?)",
            id, "Utilisateur " + role, id + "@example.test", "!aucune-connexion", role);
        return id;
    }

    private double latitude(double kmNord) {
        return LATITUDE_BASE + kmNord / KM_PAR_DEGRE;
    }

    private double longitude(double kmEst) {
        return longitudeBase + kmEst / (KM_PAR_DEGRE * Math.cos(Math.toRadians(LATITUDE_BASE)));
    }

    private static Timestamp ts(LocalDateTime t) {
        return Timestamp.valueOf(t);
    }
}
