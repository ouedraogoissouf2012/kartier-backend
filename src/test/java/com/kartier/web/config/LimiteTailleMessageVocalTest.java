package com.kartier.web.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.kartier.domain.model.audio.EnregistrementVocal;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Limite multipart propre aux messages vocaux (#12). La limite du conteneur ({@code spring.servlet.multipart}) est
 * globale et vaut 5 Mo pour les pièces d'identité (#8) ; ce filtre refuse en amont, sur la seule taille annoncée
 * ({@code Content-Length}), toute requête d'envoi de message vocal plus lourde qu'un fichier de 2 Mio et son
 * enveloppe : le corps n'est jamais lu ni analysé.
 */
class LimiteTailleMessageVocalTest {

    private final ObjectMapper json = JsonMapper.builder().addModule(new JavaTimeModule()).build();
    private final LimiteTailleMessageVocal filtre = new LimiteTailleMessageVocal(json);

    @Test
    @DisplayName("la limite vaut le fichier maximal du domaine plus 64 Kio d'enveloppe multipart")
    void valeurDeLaLimite() {
        assertThat(LimiteTailleMessageVocal.TAILLE_MAX_REQUETE).isEqualTo(EnregistrementVocal.TAILLE_MAX_OCTETS + 64 * 1024);
    }

    @Test
    @DisplayName("envoi annoncé au-delà de la limite : 413 JSON, connexion fermée, la requête ne va pas plus loin")
    void auDela() throws Exception {
        MockHttpServletRequest requete = envoi(LimiteTailleMessageVocal.TAILLE_MAX_REQUETE + 1);
        MockHttpServletResponse reponse = new MockHttpServletResponse();
        MockFilterChain suite = new MockFilterChain();

        filtre.doFilter(requete, reponse, suite);

        assertThat(suite.getRequest()).as("requête transmise").isNull();
        assertThat(reponse.getStatus()).isEqualTo(413);
        assertThat(reponse.getContentType()).startsWith("application/json");
        assertThat(reponse.getHeader("Connection")).isEqualTo("close");
        assertThat(json.readTree(reponse.getContentAsByteArray()).get("status").asInt()).isEqualTo(413);
        assertThat(json.readTree(reponse.getContentAsByteArray()).get("message").asText())
            .isEqualTo("Le message vocal dépasse la taille maximale de 2 Mo");
        // #28 : le même code que le refus du domaine, et l'identifiant de corrélation de la requête.
        assertThat(json.readTree(reponse.getContentAsByteArray()).get("code").asText()).isEqualTo("MESSAGE_VOCAL_TROP_VOLUMINEUX");
        assertThat(json.readTree(reponse.getContentAsByteArray()).get("correlationId").asText())
            .isEqualTo(IdentifiantCorrelation.de(requete));
    }

    @Test
    @DisplayName("envoi annoncé exactement à la limite : transmis")
    void aLaLimite() throws Exception {
        MockFilterChain suite = new MockFilterChain();

        filtre.doFilter(envoi(LimiteTailleMessageVocal.TAILLE_MAX_REQUETE), new MockHttpServletResponse(), suite);

        assertThat(suite.getRequest()).isNotNull();
    }

    @Test
    @DisplayName("taille inconnue (envoi par morceaux) : transmis ; le contrôleur et le domaine contrôlent ensuite")
    void tailleInconnue() throws Exception {
        MockHttpServletRequest requete = new MockHttpServletRequest("POST", "/api/v1/messages/audio");
        MockFilterChain suite = new MockFilterChain();

        filtre.doFilter(requete, new MockHttpServletResponse(), suite);

        assertThat(requete.getContentLengthLong()).isEqualTo(-1);
        assertThat(suite.getRequest()).isNotNull();
    }

    @Test
    @DisplayName("chemin d'envoi avec paramètre de chemin (« ;x=1 ») : limité aussi")
    void parametreDeChemin() throws Exception {
        MockHttpServletRequest requete = new MockHttpServletRequest("POST", "/api/v1/messages/audio;x=1");
        requete.setContent(new byte[(int) LimiteTailleMessageVocal.TAILLE_MAX_REQUETE + 1]);
        MockFilterChain suite = new MockFilterChain();

        filtre.doFilter(requete, new MockHttpServletResponse(), suite);

        assertThat(suite.getRequest()).isNull();
    }

    @Test
    @DisplayName("autres requêtes (pièce d'identité de 5 Mo, écoute, autre chemin) : jamais limitées par ce filtre")
    void autresRequetes() throws Exception {
        long cinqMo = 5L * 1024 * 1024;
        for (MockHttpServletRequest requete : new MockHttpServletRequest[]{
            avecTaille(new MockHttpServletRequest("POST", "/api/v1/prestataires/kyc/submit"), cinqMo),
            avecTaille(new MockHttpServletRequest("GET", "/api/v1/messages/audio"), cinqMo),
            avecTaille(new MockHttpServletRequest("PUT", "/api/v1/messages/audio"), cinqMo),
            avecTaille(new MockHttpServletRequest("POST", "/api/v1/messages/audioX"), cinqMo)}) {
            MockFilterChain suite = new MockFilterChain();

            filtre.doFilter(requete, new MockHttpServletResponse(), suite);

            assertThat(suite.getRequest()).as(requete.getMethod() + " " + requete.getRequestURI()).isNotNull();
        }
    }

    private static MockHttpServletRequest envoi(long taille) {
        return avecTaille(new MockHttpServletRequest("POST", "/api/v1/messages/audio"), taille);
    }

    private static MockHttpServletRequest avecTaille(MockHttpServletRequest requete, long taille) {
        requete.setContent(new byte[(int) taille]);
        return requete;
    }
}
