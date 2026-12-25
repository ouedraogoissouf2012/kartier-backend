package com.kartier.domain.model.audio;

import com.kartier.domain.exception.MessageVocalInvalideException;
import com.kartier.domain.exception.MessageVocalTropVolumineuxException;

import java.time.Duration;
import java.util.Objects;

/**
 * Le fichier d'un message vocal (#12) : son contenu, son format réel et sa durée mesurée par le serveur. Instance
 * immuable : le contenu est copié à l'entrée et à la sortie.
 */
public final class EnregistrementVocal {

    /**
     * 2 Mio : une minute de voix tient en 250 à 500 Ko en AAC ou en Opus. Le filtre {@code LimiteTailleMessageVocal}
     * refuse les requêtes plus lourdes avant leur lecture ({@code LimiteTailleMessageVocalTest} échoue si les deux
     * divergent).
     */
    public static final long TAILLE_MAX_OCTETS = 2L * 1024 * 1024;

    /** Durée maximale annoncée aux clients : un client arrête l'enregistrement à 60 s. */
    public static final Duration DUREE_MAX = Duration.ofSeconds(60);

    /**
     * Marge pour ce qu'un enregistrement arrêté à 60 s mesure réellement : remplissage des encodeurs (amorce AAC de
     * 1 024 à 2 112 échantillons, dernière trame complétée, soit jusqu'à 0,15 s à 16 kHz) et imprécision du minuteur
     * qui arrête l'enregistreur.
     */
    public static final Duration MARGE_ENCODAGE = Duration.ofMillis(500);

    /** Durée mesurée au-delà de laquelle un message est refusé : 60,5 s. */
    public static final Duration DUREE_MESUREE_MAX = DUREE_MAX.plus(MARGE_ENCODAGE);

    private final byte[] contenu;
    private final FormatAudio format;
    private final Duration duree;

    private EnregistrementVocal(byte[] contenu, FormatAudio format, Duration duree) {
        this.contenu = contenu;
        this.format = format;
        this.duree = duree;
    }

    /**
     * Fichier envoyé par un participant. Contrôles dans cet ordre : non vide, au plus {@link #TAILLE_MAX_OCTETS},
     * format reconnu à ses octets ({@link FormatAudio#detecter}), structure conforme à ce format, au moins un
     * échantillon, durée mesurée d'au plus {@link #DUREE_MESUREE_MAX}. Aucune durée annoncée par le client n'est
     * consultée. La durée retenue est arrondie à la milliseconde supérieure.
     *
     * @throws MessageVocalTropVolumineuxException si le contenu dépasse la taille maximale
     * @throws MessageVocalInvalideException       dans tous les autres cas de refus
     */
    public static EnregistrementVocal depuis(byte[] contenu) {
        if (contenu == null || contenu.length == 0) {
            throw MessageVocalInvalideException.vide();
        }
        if (contenu.length > TAILLE_MAX_OCTETS) {
            throw new MessageVocalTropVolumineuxException();
        }
        FormatAudio format = FormatAudio.detecter(contenu).orElseThrow(MessageVocalInvalideException::formatNonAccepte);
        Duration mesuree = format.mesurer(contenu);
        if (mesuree.isZero() || mesuree.isNegative()) {
            throw MessageVocalInvalideException.sansEchantillon();
        }
        if (mesuree.compareTo(DUREE_MESUREE_MAX) > 0) {
            throw MessageVocalInvalideException.tropLong(DUREE_MAX, mesuree);
        }
        return new EnregistrementVocal(contenu.clone(), format, Durees.alaMillisecondeSuperieure(mesuree));
    }

    /**
     * Enregistrement relu depuis le stockage, avec le format et la durée enregistrés à l'envoi. Aucun contrôle : une
     * règle plus stricte adoptée plus tard ne doit pas rendre illisible un message déjà envoyé.
     */
    public static EnregistrementVocal relu(byte[] contenu, FormatAudio format, Duration duree) {
        return new EnregistrementVocal(Objects.requireNonNull(contenu, "contenu").clone(),
            Objects.requireNonNull(format, "format"), Objects.requireNonNull(duree, "duree"));
    }

    public byte[] contenu() {
        return contenu.clone();
    }

    public FormatAudio format() {
        return format;
    }

    public Duration duree() {
        return duree;
    }

    public int taille() {
        return contenu.length;
    }
}
