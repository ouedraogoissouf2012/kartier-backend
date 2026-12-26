package com.kartier.support;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

/**
 * Lecture complète d'une liste paginée par HTTP (#32, ADR 0013), en suivant l'en-tête {@code X-Curseur-Suivant} jusqu'à la
 * dernière page. Pour les tests d'intégration qui cherchent leurs données dans une liste <b>partagée</b> par tous les
 * tests (comptes, files d'examen des administrateurs) : la première page n'en montre plus qu'une partie.
 */
public final class PagesHttp {

    private static final String ENTETE = "X-Curseur-Suivant";
    private static final int PAGES_MAX = 1_000;

    private PagesHttp() {
    }

    /** Tous les éléments de la liste {@code url}, pages de 100, dans l'ordre de la liste. */
    public static List<JsonNode> toutes(MockMvc mvc, ObjectMapper json, String url, String jeton) throws Exception {
        List<JsonNode> elements = new ArrayList<>();
        String curseur = null;
        for (int page = 0; page < PAGES_MAX; page++) {
            MockHttpServletRequestBuilder requete = get(url).param("taille", "100")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + jeton);
            if (curseur != null) {
                requete.param("curseur", curseur);
            }
            MockHttpServletResponse reponse = mvc.perform(requete).andReturn().getResponse();
            String corps = reponse.getContentAsString(StandardCharsets.UTF_8);
            if (reponse.getStatus() != 200) {
                throw new AssertionError("GET " + url + " : " + reponse.getStatus() + " " + corps);
            }
            json.readTree(corps).forEach(elements::add);
            curseur = reponse.getHeader(ENTETE);
            if (curseur == null) {
                return elements;
            }
        }
        throw new AssertionError("plus de " + PAGES_MAX + " pages : les curseurs ne progressent pas");
    }
}
