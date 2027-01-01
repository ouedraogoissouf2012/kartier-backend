package com.kartier.web.controller;

import com.kartier.application.port.in.GetHeatmapDemandesUseCase;
import com.kartier.application.port.in.GetHeatmapDemandesUseCase.Query;
import com.kartier.application.port.in.GetRetentionCohortesUseCase;
import com.kartier.bootstrap.config.SecurityConfig;
import com.kartier.domain.exception.AccesAnalyticsRefuseException;
import com.kartier.domain.exception.PlageCohortesInvalideException;
import com.kartier.domain.model.CategorieService;
import com.kartier.domain.model.UserRole;
import com.kartier.domain.model.cohorte.EffectifsCohorte;
import com.kartier.domain.model.cohorte.JalonRetention;
import com.kartier.domain.model.cohorte.PlageCohortes;
import com.kartier.domain.model.cohorte.RetentionCohortes;
import com.kartier.domain.model.heatmap.ActiviteQuartier;
import com.kartier.domain.model.heatmap.ActiviteQuartiers;
import com.kartier.domain.model.heatmap.DemandesHorsCarte;
import com.kartier.domain.model.heatmap.Heatmap;
import com.kartier.domain.model.heatmap.PeriodeHeatmap;
import com.kartier.domain.model.heatmap.QuartierCarte;
import com.kartier.domain.model.heatmap.RepartitionNotes;
import com.kartier.domain.vo.GeoLocation;
import com.kartier.infrastructure.security.AuthentificationParJeton;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Contrat HTTP de {@code GET /api/v1/admin/analytics/heatmap?periode=…} (#15), avec la vraie configuration de sécurité :
 * réservé au rôle ADMIN du jeton (vérifié à nouveau en base par le use case), période dans un ensemble fermé.
 */
@WebMvcTest(controllers = AdminAnalyticsController.class)
@Import(SecurityConfig.class)
class AdminAnalyticsControllerTest {

    private static final String ADMINISTRATEUR = "adadadad-0000-0000-0000-000000000001";
    private static final UUID ADMIN = UUID.fromString(ADMINISTRATEUR);
    private static final String URL = "/api/v1/admin/analytics/heatmap";
    private static final LocalDateTime CALCULE_LE = LocalDateTime.of(2026, 12, 25, 10, 0, 0, 123_456_000);
    private static final QuartierCarte ANGRE = new QuartierCarte(
        UUID.fromString("40000000-0000-0000-0000-000000000001"), "Angré", "Abidjan", new GeoLocation(5.395, -3.989), 2.0);
    private static final QuartierCarte RIVIERA = new QuartierCarte(
        UUID.fromString("40000000-0000-0000-0000-000000000002"), "Riviera", "Abidjan", new GeoLocation(5.37, -3.965), 1.5);

    @Autowired
    private MockMvc mvc;

    @MockBean
    private GetHeatmapDemandesUseCase getHeatmapDemandesUseCase;

    @MockBean
    private GetRetentionCohortesUseCase getRetentionCohortesUseCase;

    @MockBean
    private AuthentificationParJeton authentificationParJeton;

    @Test
    @WithMockUser(username = ADMINISTRATEUR, roles = "ADMIN")
    @DisplayName("200 : période, fenêtre, date du calcul et validité, règles, couverture, et par quartier des agrégats seulement")
    void heatmap() throws Exception {
        when(getHeatmapDemandesUseCase.execute(new Query(ADMIN, PeriodeHeatmap.SEPT_JOURS))).thenReturn(Heatmap.calculer(
            PeriodeHeatmap.SEPT_JOURS, CALCULE_LE, CALCULE_LE.plusHours(1), new ActiviteQuartiers(List.of(
                new ActiviteQuartier(RIVIERA, Map.of(), new RepartitionNotes(0, 0, 0, 1, 1)),
                new ActiviteQuartier(ANGRE, Map.of(CategorieService.PLOMBERIE, 3L, CategorieService.CUISINE, 3L,
                    CategorieService.MENAGE, 1L), new RepartitionNotes(1, 0, 1, 2, 4))),
                new DemandesHorsCarte(2, 1))));

        mvc.perform(get(URL).param("periode", "7j"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.periode").value("7j"))
            .andExpect(jsonPath("$.debut").value("2026-12-18T10:00:00.123456"))
            .andExpect(jsonPath("$.calculeLe").value("2026-12-25T10:00:00.123456"))
            .andExpect(jsonPath("$.valableJusqua").value("2026-12-25T11:00:00.123456"))
            .andExpect(jsonPath("$.regles.noteSatisfaisante").value(4))
            .andExpect(jsonPath("$.regles.notesMinimales").value(5))
            .andExpect(jsonPath("$.couverture.demandes").value(10))
            .andExpect(jsonPath("$.couverture.rattachees").value(7))
            .andExpect(jsonPath("$.couverture.sansCoordonnees").value(2))
            .andExpect(jsonPath("$.couverture.horsZone").value(1))
            .andExpect(jsonPath("$.quartiers", hasSize(2)))
            .andExpect(jsonPath("$.quartiers[0].quartierId").value(ANGRE.id().toString()))
            .andExpect(jsonPath("$.quartiers[0].nom").value("Angré"))
            .andExpect(jsonPath("$.quartiers[0].ville").value("Abidjan"))
            .andExpect(jsonPath("$.quartiers[0].latitude").value(5.395))
            .andExpect(jsonPath("$.quartiers[0].longitude").value(-3.989))
            .andExpect(jsonPath("$.quartiers[0].rayonKm").value(2.0))
            .andExpect(jsonPath("$.quartiers[0].demandes").value(7))
            .andExpect(jsonPath("$.quartiers[0].categorieDominante").value("CUISINE"))
            .andExpect(jsonPath("$.quartiers[0].categories", hasSize(3)))
            .andExpect(jsonPath("$.quartiers[0].categories[0].categorie").value("CUISINE"))
            .andExpect(jsonPath("$.quartiers[0].categories[0].demandes").value(3))
            .andExpect(jsonPath("$.quartiers[0].categories[1].categorie").value("PLOMBERIE"))
            .andExpect(jsonPath("$.quartiers[0].categories[2].categorie").value("MENAGE"))
            .andExpect(jsonPath("$.quartiers[0].categories[2].demandes").value(1))
            .andExpect(jsonPath("$.quartiers[0].satisfaction.statut").value("CALCULE"))
            .andExpect(jsonPath("$.quartiers[0].satisfaction.taux").value(75.0))
            .andExpect(jsonPath("$.quartiers[0].satisfaction.notes").value(8))
            .andExpect(jsonPath("$.quartiers[0].satisfaction.notesSatisfaisantes").value(6))
            .andExpect(jsonPath("$.quartiers[1].nom").value("Riviera"))
            .andExpect(jsonPath("$.quartiers[1].demandes").value(0))
            .andExpect(jsonPath("$.quartiers[1].categorieDominante").value(nullValue()))
            .andExpect(jsonPath("$.quartiers[1].categories", hasSize(0)))
            .andExpect(jsonPath("$.quartiers[1].satisfaction.statut").value("NON_CALCULE"))
            .andExpect(jsonPath("$.quartiers[1].satisfaction.taux").value(nullValue()))
            .andExpect(jsonPath("$.quartiers[1].satisfaction.notes").value(2))
            .andExpect(jsonPath("$.quartiers[1].satisfaction.notesSatisfaisantes").value(nullValue()))
            // Taux au dixième, jamais en notation scientifique.
            .andExpect(content().string(containsString("\"taux\":75.0,")))
            // Agrégats seulement : aucun identifiant de personne, aucune coordonnée de demande.
            .andExpect(content().string(not(containsString("client"))))
            .andExpect(content().string(not(containsString("prestataire"))))
            .andExpect(content().string(not(containsString("email"))));

        verify(getHeatmapDemandesUseCase).execute(new Query(ADMIN, PeriodeHeatmap.SEPT_JOURS));
    }

    @ParameterizedTest(name = "{0} → {1}")
    @CsvSource({"7j, SEPT_JOURS", "30j, TRENTE_JOURS", "90j, QUATRE_VINGT_DIX_JOURS"})
    @WithMockUser(username = ADMINISTRATEUR, roles = "ADMIN")
    @DisplayName("chaque période acceptée est transmise au use case, et renvoyée telle qu'écrite")
    void periodes(String code, PeriodeHeatmap periode) throws Exception {
        when(getHeatmapDemandesUseCase.execute(new Query(ADMIN, periode))).thenReturn(
            Heatmap.calculer(periode, CALCULE_LE, CALCULE_LE.plusHours(1), ActiviteQuartiers.AUCUNE));

        mvc.perform(get(URL).param("periode", code))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.periode").value(code))
            .andExpect(jsonPath("$.quartiers", hasSize(0)));

        verify(getHeatmapDemandesUseCase).execute(new Query(ADMIN, periode));
    }

    @ParameterizedTest(name = "« {0} »")
    @ValueSource(strings = {"", " ", "7", "7J", "14j", "365j", "SEPT_JOURS", "7j<script>"})
    @WithMockUser(username = ADMINISTRATEUR, roles = "ADMIN")
    @DisplayName("période hors de l'ensemble : 400 qui liste les valeurs acceptées, sans renvoyer la valeur reçue, sans calcul")
    void periodeInvalide(String periode) throws Exception {
        mvc.perform(get(URL).param("periode", periode))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.status").value(400))
            .andExpect(jsonPath("$.message").value("Période invalide : valeurs acceptées 7j, 30j, 90j"));

        verifyNoInteractions(getHeatmapDemandesUseCase);
    }

    @Test
    @WithMockUser(username = ADMINISTRATEUR, roles = "ADMIN")
    @DisplayName("période absente : 400 qui nomme le paramètre, sans calcul")
    void periodeAbsente() throws Exception {
        mvc.perform(get(URL))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.message").value("Paramètre « periode » manquant"));

        verifyNoInteractions(getHeatmapDemandesUseCase);
    }

    @ParameterizedTest
    @ValueSource(strings = {"CLIENT", "PRESTATAIRE"})
    @DisplayName("client ou prestataire : 403, le use case n'est jamais appelé")
    void nonAdministrateur(String role) throws Exception {
        mvc.perform(get(URL).param("periode", "7j")
                .with(user(ADMINISTRATEUR).roles(role)))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.message").value("Accès refusé"));

        verifyNoInteractions(getHeatmapDemandesUseCase);
    }

    @Test
    @DisplayName("sans authentification : refusé, le use case n'est jamais appelé")
    void nonAuthentifie() throws Exception {
        mvc.perform(get(URL).param("periode", "7j"))
            .andExpect(status().isForbidden());

        verifyNoInteractions(getHeatmapDemandesUseCase);
    }

    @Test
    @WithMockUser(username = ADMINISTRATEUR, roles = "ADMIN")
    @DisplayName("rôle ADMIN dans le jeton, mais administrateur désactivé en base : 403 du use case")
    void administrateurDesactive() throws Exception {
        when(getHeatmapDemandesUseCase.execute(any())).thenThrow(AccesAnalyticsRefuseException.reserveAuxAdministrateurs());

        mvc.perform(get(URL).param("periode", "30j"))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.message").value("Réservé aux administrateurs"));
    }

    /**
     * Contrat HTTP de {@code GET /api/v1/admin/analytics/cohorts?depuis=AAAA-MM&jusqua=AAAA-MM} (#17) : réservé au rôle
     * ADMIN du jeton (vérifié à nouveau en base par le use case), mois facultatifs écrits AAAA-MM.
     */
    @Nested
    @DisplayName("cohortes")
    class Cohortes {

        private static final String COHORTES = "/api/v1/admin/analytics/cohorts";
        private static final PlageCohortes AOUT_SEPTEMBRE = new PlageCohortes(YearMonth.of(2026, 8), YearMonth.of(2026, 9));

        @Test
        @WithMockUser(username = ADMINISTRATEUR, roles = "ADMIN")
        @DisplayName("200 : plage, instant du calcul, règles, puis par mois l'ensemble, les clients et les prestataires ; des comptes seulement")
        void cohortes() throws Exception {
            when(getRetentionCohortesUseCase.execute(new GetRetentionCohortesUseCase.Query(
                ADMIN, YearMonth.of(2026, 8), YearMonth.of(2026, 9)))).thenReturn(RetentionCohortes.calculer(
                AOUT_SEPTEMBRE, CALCULE_LE, CALCULE_LE.plusHours(1), List.of(
                    new EffectifsCohorte(YearMonth.of(2026, 8), UserRole.CLIENT, 10, actifs(4, 2, 1)),
                    new EffectifsCohorte(YearMonth.of(2026, 8), UserRole.PRESTATAIRE, 2, actifs(2, 1, 0)),
                    new EffectifsCohorte(YearMonth.of(2026, 9), UserRole.CLIENT, 3, actifs(1, 1, 1)))));

            mvc.perform(get(COHORTES).param("depuis", "2026-08").param("jusqua", "2026-09"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.depuis").value("2026-08"))
                .andExpect(jsonPath("$.jusqua").value("2026-09"))
                .andExpect(jsonPath("$.calculeLe").value("2026-12-25T10:00:00.123456"))
                .andExpect(jsonPath("$.valableJusqua").value("2026-12-25T11:00:00.123456"))
                .andExpect(jsonPath("$.regles.fenetreActiviteJours").value(30))
                .andExpect(jsonPath("$.regles.jalons", hasSize(3)))
                .andExpect(jsonPath("$.regles.jalons[0].jalon").value("J30"))
                .andExpect(jsonPath("$.regles.jalons[0].debutJours").value(0))
                .andExpect(jsonPath("$.regles.jalons[0].finJours").value(30))
                .andExpect(jsonPath("$.regles.jalons[2].jalon").value("J90"))
                .andExpect(jsonPath("$.regles.jalons[2].debutJours").value(60))
                .andExpect(jsonPath("$.regles.jalons[2].finJours").value(90))
                .andExpect(jsonPath("$.cohortes", hasSize(2)))
                .andExpect(jsonPath("$.cohortes[0].mois").value("2026-08"))
                .andExpect(jsonPath("$.cohortes[0].ensemble.inscrits").value(12))
                .andExpect(jsonPath("$.cohortes[0].ensemble.retention", hasSize(3)))
                .andExpect(jsonPath("$.cohortes[0].ensemble.retention[0].jalon").value("J30"))
                .andExpect(jsonPath("$.cohortes[0].ensemble.retention[0].statut").value("MESUREE"))
                .andExpect(jsonPath("$.cohortes[0].ensemble.retention[0].observableLe").value("2026-10-01T00:00:00"))
                .andExpect(jsonPath("$.cohortes[0].ensemble.retention[0].actifs").value(6))
                .andExpect(jsonPath("$.cohortes[0].ensemble.retention[0].taux").value(50.0))
                .andExpect(jsonPath("$.cohortes[0].ensemble.retention[2].taux").value(8.3))
                .andExpect(jsonPath("$.cohortes[0].clients.inscrits").value(10))
                .andExpect(jsonPath("$.cohortes[0].clients.retention[1].taux").value(20.0))
                .andExpect(jsonPath("$.cohortes[0].prestataires.inscrits").value(2))
                .andExpect(jsonPath("$.cohortes[0].prestataires.retention[2].actifs").value(0))
                .andExpect(jsonPath("$.cohortes[0].prestataires.retention[2].taux").value(0.0))
                .andExpect(jsonPath("$.cohortes[1].mois").value("2026-09"))
                .andExpect(jsonPath("$.cohortes[1].clients.retention[2].statut").value("EN_COURS"))
                .andExpect(jsonPath("$.cohortes[1].clients.retention[2].observableLe").value("2026-12-30T00:00:00"))
                .andExpect(jsonPath("$.cohortes[1].clients.retention[2].actifs").value(nullValue()))
                .andExpect(jsonPath("$.cohortes[1].clients.retention[2].taux").value(nullValue()))
                .andExpect(jsonPath("$.cohortes[1].prestataires.inscrits").value(0))
                .andExpect(jsonPath("$.cohortes[1].prestataires.retention[0].statut").value("SANS_INSCRIT"))
                .andExpect(jsonPath("$.cohortes[1].prestataires.retention[0].taux").value(nullValue()))
                // Taux au dixième, jamais en notation scientifique ; un en cours n'est jamais 0 %.
                .andExpect(content().string(containsString("\"actifs\":6,\"taux\":50.0}")))
                .andExpect(content().string(containsString("\"statut\":\"EN_COURS\",\"observableLe\":\"2026-12-30T00:00:00\","
                    + "\"actifs\":null,\"taux\":null")))
                // Des comptes seulement : aucun identifiant, aucune donnée de personne.
                .andExpect(content().string(not(containsString("email"))))
                .andExpect(content().string(not(containsString("\"id\""))))
                .andExpect(content().string(not(containsString("Id\""))));

            verify(getRetentionCohortesUseCase).execute(
                new GetRetentionCohortesUseCase.Query(ADMIN, YearMonth.of(2026, 8), YearMonth.of(2026, 9)));
        }

        @Test
        @WithMockUser(username = ADMINISTRATEUR, roles = "ADMIN")
        @DisplayName("sans paramètre : mois absents transmis tels quels (valeurs par défaut du use case)")
        void sansParametre() throws Exception {
            when(getRetentionCohortesUseCase.execute(new GetRetentionCohortesUseCase.Query(ADMIN, null, null)))
                .thenReturn(RetentionCohortes.calculer(AOUT_SEPTEMBRE, CALCULE_LE, CALCULE_LE.plusHours(1), List.of()));

            mvc.perform(get(COHORTES))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cohortes", hasSize(2)))
                .andExpect(jsonPath("$.cohortes[0].ensemble.inscrits").value(0));

            verify(getRetentionCohortesUseCase).execute(new GetRetentionCohortesUseCase.Query(ADMIN, null, null));
        }

        @Test
        @WithMockUser(username = ADMINISTRATEUR, roles = "ADMIN")
        @DisplayName("un seul mois donné : l'autre absent")
        void unSeulMois() throws Exception {
            when(getRetentionCohortesUseCase.execute(any()))
                .thenReturn(RetentionCohortes.calculer(AOUT_SEPTEMBRE, CALCULE_LE, CALCULE_LE.plusHours(1), List.of()));

            mvc.perform(get(COHORTES).param("jusqua", "2026-09")).andExpect(status().isOk());
            mvc.perform(get(COHORTES).param("depuis", "2026-08")).andExpect(status().isOk());

            verify(getRetentionCohortesUseCase).execute(new GetRetentionCohortesUseCase.Query(ADMIN, null, YearMonth.of(2026, 9)));
            verify(getRetentionCohortesUseCase).execute(new GetRetentionCohortesUseCase.Query(ADMIN, YearMonth.of(2026, 8), null));
        }

        @ParameterizedTest(name = "« {0} »")
        @ValueSource(strings = {"", " ", "2026-1", "2026-13", "2026/08", "202608", "2026-08-01", "+2026-08", "août", "2026-08<script>"})
        @WithMockUser(username = ADMINISTRATEUR, roles = "ADMIN")
        @DisplayName("mois mal écrit : 400 qui nomme le paramètre, sans renvoyer la valeur reçue, sans calcul")
        void moisInvalide(String mois) throws Exception {
            mvc.perform(get(COHORTES).param("depuis", mois))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("Mois invalide pour « depuis » : format attendu AAAA-MM (par exemple 2026-01)"));
            mvc.perform(get(COHORTES).param("depuis", "2026-08").param("jusqua", mois))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Mois invalide pour « jusqua » : format attendu AAAA-MM (par exemple 2026-01)"));

            verifyNoInteractions(getRetentionCohortesUseCase);
        }

        @Test
        @WithMockUser(username = ADMINISTRATEUR, roles = "ADMIN")
        @DisplayName("plage refusée par le use case (après le mois en cours, trop longue) : 400 avec son message")
        void plageRefusee() throws Exception {
            when(getRetentionCohortesUseCase.execute(any()))
                .thenThrow(new PlageCohortesInvalideException("« jusqua » ne peut pas dépasser le mois en cours"));

            mvc.perform(get(COHORTES).param("jusqua", "2030-01"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("« jusqua » ne peut pas dépasser le mois en cours"));
        }

        @ParameterizedTest
        @ValueSource(strings = {"CLIENT", "PRESTATAIRE"})
        @DisplayName("client ou prestataire : 403, le use case n'est jamais appelé")
        void nonAdministrateur(String role) throws Exception {
            mvc.perform(get(COHORTES).with(user(ADMINISTRATEUR).roles(role)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("Accès refusé"));

            verifyNoInteractions(getRetentionCohortesUseCase);
        }

        @Test
        @DisplayName("sans authentification : refusé, le use case n'est jamais appelé")
        void nonAuthentifie() throws Exception {
            mvc.perform(get(COHORTES)).andExpect(status().isForbidden());

            verifyNoInteractions(getRetentionCohortesUseCase);
        }

        @Test
        @WithMockUser(username = ADMINISTRATEUR, roles = "ADMIN")
        @DisplayName("rôle ADMIN dans le jeton, mais administrateur désactivé en base : 403 du use case")
        void administrateurDesactive() throws Exception {
            when(getRetentionCohortesUseCase.execute(any())).thenThrow(AccesAnalyticsRefuseException.reserveAuxAdministrateurs());

            mvc.perform(get(COHORTES))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("Réservé aux administrateurs"));
        }

        private static Map<JalonRetention, Long> actifs(long j30, long j60, long j90) {
            return Map.of(JalonRetention.J30, j30, JalonRetention.J60, j60, JalonRetention.J90, j90);
        }
    }
}
