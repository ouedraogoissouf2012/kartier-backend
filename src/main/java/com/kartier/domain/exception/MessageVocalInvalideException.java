package com.kartier.domain.exception;

import java.time.Duration;

/**
 * Message vocal refusé par le domaine (#12), traduit en 400 : fichier vide, format non accepté, structure illisible,
 * aucun échantillon audio, ou durée mesurée au-delà de la limite. Un fichier trop volumineux est un cas particulier
 * ({@link MessageVocalTropVolumineuxException}, 413).
 */
public class MessageVocalInvalideException extends SaisieInvalideException {

    protected MessageVocalInvalideException(String message) {
        this(CodeRefus.MESSAGE_VOCAL_INVALIDE, message);
    }

    protected MessageVocalInvalideException(CodeRefus code, String message) {
        super(code, message);
    }

    public static MessageVocalInvalideException vide() {
        return new MessageVocalInvalideException("Le message vocal est vide");
    }

    public static MessageVocalInvalideException formatNonAccepte() {
        return new MessageVocalInvalideException(
            "Format non accepté : le message vocal doit être un fichier M4A (AAC), Ogg (Opus) ou MP3");
    }

    /** @param format nom du format reconnu à la signature (« M4A », « Ogg », « MP3 ») */
    public static MessageVocalInvalideException illisible(String format, String cause) {
        return new MessageVocalInvalideException("Fichier " + format + " illisible : " + cause);
    }

    public static MessageVocalInvalideException sansEchantillon() {
        return new MessageVocalInvalideException("Le message vocal ne contient aucun échantillon audio");
    }

    /** @param mesuree durée mesurée par le serveur, affichée au dixième de seconde supérieur */
    public static MessageVocalInvalideException tropLong(Duration limite, Duration mesuree) {
        return new MessageVocalInvalideException("Le message vocal dépasse " + limite.toSeconds()
            + " secondes (durée mesurée : " + afficher(mesuree) + ")");
    }

    private static String afficher(Duration duree) {
        if (duree.compareTo(Duration.ofHours(1)) > 0) {
            return "plus d'une heure";
        }
        long dixiemes = Math.ceilDiv(duree.toNanos(), 100_000_000L);
        return dixiemes / 10 + "," + dixiemes % 10 + " s";
    }
}
