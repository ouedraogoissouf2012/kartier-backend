package com.kartier.web.config;

import jakarta.servlet.ServletException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.io.IOException;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Identifiant de corrélation d'une requête (#28) : tiré par le serveur, posé dans l'en-tête de réponse et dans le contexte
 * de journalisation pendant le traitement, retiré ensuite, y compris quand le traitement échoue.
 */
class IdentifiantCorrelationTest {

    private final IdentifiantCorrelation filtre = new IdentifiantCorrelation();

    @Test
    @DisplayName("pendant le traitement : même identifiant dans l'en-tête, la requête et le contexte ; contexte vidé après")
    void posePendantLeTraitement() throws Exception {
        MockHttpServletRequest requete = new MockHttpServletRequest("GET", "/api/v1/demandes/mes-demandes");
        MockHttpServletResponse reponse = new MockHttpServletResponse();
        AtomicReference<String> vuPendant = new AtomicReference<>();

        filtre.doFilter(requete, reponse, (req, rep) -> vuPendant.set(MDC.get(IdentifiantCorrelation.CLE_MDC)));

        String entete = reponse.getHeader(IdentifiantCorrelation.ENTETE);
        assertThat(UUID.fromString(entete)).isNotNull();
        assertThat(vuPendant.get()).isEqualTo(entete);
        assertThat(IdentifiantCorrelation.de(requete)).isEqualTo(entete);
        assertThat(MDC.get(IdentifiantCorrelation.CLE_MDC)).isNull();
    }

    @Test
    @DisplayName("traitement en échec : le contexte de journalisation est vidé quand même (pas de fuite vers la requête suivante du fil)")
    void contexteVideMemeEnEchec() {
        MockHttpServletRequest requete = new MockHttpServletRequest("GET", "/x");

        assertThatThrownBy(() -> filtre.doFilter(requete, new MockHttpServletResponse(), (req, rep) -> {
            throw new ServletException("échec");
        })).isInstanceOf(ServletException.class);
        assertThat(MDC.get(IdentifiantCorrelation.CLE_MDC)).isNull();
    }

    @Test
    @DisplayName("un identifiant par requête ; celui que le client envoie est ignoré")
    void unParRequeteEtJamaisCeluiDuClient() throws ServletException, IOException {
        MockHttpServletRequest premiere = new MockHttpServletRequest("GET", "/x");
        premiere.addHeader(IdentifiantCorrelation.ENTETE, "identifiant-du-client");
        MockHttpServletResponse premiereReponse = new MockHttpServletResponse();
        MockHttpServletResponse secondeReponse = new MockHttpServletResponse();

        filtre.doFilter(premiere, premiereReponse, new MockFilterChain());
        filtre.doFilter(new MockHttpServletRequest("GET", "/x"), secondeReponse, new MockFilterChain());

        assertThat(premiereReponse.getHeader(IdentifiantCorrelation.ENTETE)).isNotEqualTo("identifiant-du-client");
        assertThat(secondeReponse.getHeader(IdentifiantCorrelation.ENTETE))
            .isNotEqualTo(premiereReponse.getHeader(IdentifiantCorrelation.ENTETE));
    }

    @Test
    @DisplayName("hors du filtre (composant testé seul) : un identifiant est créé, puis toujours le même pour la requête")
    void horsDuFiltre() {
        MockHttpServletRequest requete = new MockHttpServletRequest("GET", "/x");

        String premier = IdentifiantCorrelation.de(requete);

        assertThat(UUID.fromString(premier)).isNotNull();
        assertThat(IdentifiantCorrelation.de(requete)).isEqualTo(premier);
    }
}
