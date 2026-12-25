package com.kartier.web.controller;

import com.kartier.application.port.in.GetHeatmapDemandesUseCase;
import com.kartier.application.port.in.GetHeatmapDemandesUseCase.Query;
import com.kartier.bootstrap.config.SecurityConfig;
import com.kartier.domain.exception.AccesAnalyticsRefuseException;
import com.kartier.domain.model.CategorieService;
import com.kartier.domain.model.heatmap.ActiviteQuartier;
import com.kartier.domain.model.heatmap.ActiviteQuartiers;
import com.kartier.domain.model.heatmap.DemandesHorsCarte;
import com.kartier.domain.model.heatmap.Heatmap;
import com.kartier.domain.model.heatmap.PeriodeHeatmap;
import com.kartier.domain.model.heatmap.QuartierCarte;
import com.kartier.domain.model.heatmap.RepartitionNotes;
import com.kartier.domain.vo.GeoLocation;
import com.kartier.infrastructure.security.JwtAdapter;
import org.junit.jupiter.api.DisplayName;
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
    private JwtAdapter jwtAdapter;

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
}
