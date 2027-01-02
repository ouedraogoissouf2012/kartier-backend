package com.kartier.web.websocket;

import java.util.Optional;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Destination STOMP d'une session de consultation vidéo (#40) : {@code /topic/video.{sessionId}}.
 *
 * <p>Une destination par session, et non par demande : une demande peut avoir plusieurs consultations dans le temps,
 * et un abonné à l'une n'a pas à recevoir les signaux d'une autre. Même convention que le chat
 * ({@code /topic/conversation.{id}}, #22) et le suivi ({@link DestinationSuivi}, #11) : un seul style de destination,
 * donc une seule façon de les écrire et de les filtrer dans la liste blanche.
 *
 * <p>Cette classe est la seule à construire la destination (diffusion) et à la reconnaître (autorisation des
 * abonnements) : ce que le serveur diffuse est exactement ce à quoi le participant autorisé peut s'abonner.
 *
 * <p>Reconnaissance stricte : identifiant canonique en minuscules (celui que produit {@link UUID#toString()} et donc
 * la diffusion), expression ancrée et appliquée à toute la chaîne. Un abonnement en majuscules serait accepté par
 * {@link UUID#fromString} mais ne recevrait jamais rien, le broker comparant les destinations à la lettre : il est
 * refusé plutôt que laissé muet.
 */
public final class DestinationVideo {

    private static final String PREFIXE = "/topic/video.";

    private static final Pattern MOTIF = Pattern.compile(
        "^/topic/video\\.([0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12})$");

    private DestinationVideo() {
    }

    /** Destination sur laquelle les signaux et les changements d'état de la session sont diffusés. */
    public static String de(UUID sessionId) {
        return PREFIXE + sessionId;
    }

    /** La session écoutée si {@code destination} est exactement celle d'une session vidéo, vide sinon. */
    public static Optional<UUID> sessionEcoutee(String destination) {
        if (destination == null) {
            return Optional.empty();
        }
        Matcher video = MOTIF.matcher(destination);
        return video.matches() ? Optional.of(UUID.fromString(video.group(1))) : Optional.empty();
    }
}
