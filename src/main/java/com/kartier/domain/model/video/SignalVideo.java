package com.kartier.domain.model.video;

import java.util.Objects;

/**
 * Un signal de négociation WebRTC (#40) : son type et son contenu, <strong>opaque</strong> pour le serveur.
 *
 * <p>Le serveur ne lit pas ce contenu : ni SDP, ni candidat ICE ne sont analysés. Il vérifie seulement qu'il y a
 * quelque chose à relayer et que la taille reste bornée — sans borne, deux utilisateurs pourraient se transmettre
 * des mégaoctets par le relais, que l'API rediffuserait ensuite par WebSocket (ADR 0019).
 *
 * <p>Ce contenu n'est <b>jamais journalisé</b> : une offre SDP et des candidats ICE portent les adresses IP des deux
 * appareils, donc des données personnelles que le journal des sessions n'a pas à conserver.
 *
 * @param type    nature du signal
 * @param contenu charge utile, transmise telle quelle à l'autre participant
 */
public record SignalVideo(TypeSignal type, String contenu) {

    /** Large devant une offre SDP complète (quelques kilooctets), étroit devant un canal de transfert. */
    public static final int CONTENU_LONGUEUR_MAX = 16_000;

    public SignalVideo {
        Objects.requireNonNull(type, "type");
        if (contenu == null || contenu.isBlank()) {
            throw new IllegalArgumentException("Un signal sans contenu n'a rien à relayer");
        }
        if (contenu.length() > CONTENU_LONGUEUR_MAX) {
            throw new IllegalArgumentException("Le signal dépasse " + CONTENU_LONGUEUR_MAX + " caractères ("
                + contenu.length() + ")");
        }
    }
}
