package com.kartier.web.websocket;

import java.util.Optional;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Destination STOMP du suivi GPS d'une demande (#11) : {@code /topic/tracking.{demandeId}}.
 *
 * <p>L'issue écrit {@code /topic/tracking/{demandeId}} ; la forme retenue suit la convention déjà en place pour le
 * chat ({@code /topic/conversation.{id}}, #22) : un seul style de destination, donc une seule façon de les écrire et
 * de les filtrer dans la liste blanche. Cette classe est la seule à construire la destination (diffusion) et à la
 * reconnaître (autorisation des abonnements) : ce que le serveur diffuse est exactement ce à quoi le client autorisé
 * peut s'abonner.
 *
 * <p>Reconnaissance stricte : identifiant canonique en minuscules (celui que produit {@link UUID#toString()} et donc
 * la diffusion), expression ancrée et appliquée à toute la chaîne. Un abonnement en majuscules serait accepté par
 * {@link UUID#fromString} mais ne recevrait jamais rien, le broker comparant les destinations à la lettre : il est
 * refusé plutôt que laissé muet.
 */
public final class DestinationSuivi {

    private static final String PREFIXE = "/topic/tracking.";

    private static final Pattern MOTIF = Pattern.compile(
        "^/topic/tracking\\.([0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12})$");

    private DestinationSuivi() {
    }

    /** Destination sur laquelle les positions de la demande sont diffusées. */
    public static String de(UUID demandeId) {
        return PREFIXE + demandeId;
    }

    /** La demande suivie si {@code destination} est exactement la destination de suivi d'une demande, vide sinon. */
    public static Optional<UUID> demandeSuivie(String destination) {
        if (destination == null) {
            return Optional.empty();
        }
        Matcher suivi = MOTIF.matcher(destination);
        return suivi.matches() ? Optional.of(UUID.fromString(suivi.group(1))) : Optional.empty();
    }
}
