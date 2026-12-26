package com.kartier.web.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.kartier.domain.exception.MessageVocalTropVolumineuxException;
import com.kartier.domain.model.audio.EnregistrementVocal;
import com.kartier.web.dto.response.AudioResponse;
import com.kartier.web.dto.response.ErrorResponse;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.UrlPathHelper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * Limite multipart propre à l'envoi d'un message vocal (#12). La limite du conteneur
 * ({@code spring.servlet.multipart.max-request-size}, 6 Mo) est commune à toute l'application et dimensionnée pour
 * les pièces d'identité (#8). Ce filtre, placé avant l'analyse multipart, refuse en 413 toute requête
 * {@code POST /api/v1/messages/audio} dont la taille annoncée ({@code Content-Length}) dépasse un fichier de 2 Mio et
 * son enveloppe : le corps n'est jamais lu, et la connexion est fermée.
 *
 * <p>Une requête de taille inconnue (envoi par morceaux) passe : la limite du conteneur la borne, puis le contrôleur
 * (taille de la partie) et le domaine ({@link EnregistrementVocal}) refusent tout fichier de plus de 2 Mio.
 */
@Component
public class LimiteTailleMessageVocal extends OncePerRequestFilter {

    /** Le fichier maximal et son enveloppe multipart : frontières, en-têtes des parties, identifiant de conversation. */
    public static final long TAILLE_MAX_REQUETE = EnregistrementVocal.TAILLE_MAX_OCTETS + 64 * 1024;

    private static final UrlPathHelper CHEMINS = new UrlPathHelper();

    private final ObjectMapper json;

    public LimiteTailleMessageVocal(ObjectMapper json) {
        this.json = json;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest requete) {
        String chemin = CHEMINS.getPathWithinApplication(requete);
        boolean envoi = chemin.equals(AudioResponse.CHEMIN) || chemin.startsWith(AudioResponse.CHEMIN + "/");
        return !("POST".equals(requete.getMethod()) && envoi);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest requete, HttpServletResponse reponse, FilterChain suite)
        throws ServletException, IOException {
        if (requete.getContentLengthLong() > TAILLE_MAX_REQUETE) {
            reponse.setStatus(HttpStatus.PAYLOAD_TOO_LARGE.value());
            reponse.setHeader(HttpHeaders.CONNECTION, "close");
            reponse.setContentType(MediaType.APPLICATION_JSON_VALUE);
            reponse.setCharacterEncoding(StandardCharsets.UTF_8.name());
            MessageVocalTropVolumineuxException refus = new MessageVocalTropVolumineuxException();
            json.writeValue(reponse.getOutputStream(), ErrorResponse.of(HttpStatus.PAYLOAD_TOO_LARGE.value(),
                refus.getCode().name(), refus.getMessage(), IdentifiantCorrelation.de(requete)));
            return;
        }
        suite.doFilter(requete, reponse);
    }
}
