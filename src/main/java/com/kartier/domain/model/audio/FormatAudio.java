package com.kartier.domain.model.audio;

import com.kartier.domain.exception.MessageVocalInvalideException;

import java.time.Duration;
import java.util.Optional;

/**
 * Formats acceptés pour un message vocal (#12), reconnus à leurs octets. Le nom du fichier et le {@code Content-Type}
 * annoncé par le client ne sont jamais consultés : un exécutable renommé {@code .ogg} reste un exécutable.
 *
 * <ul>
 *   <li>M4A : boîte {@code ftyp} en tête (octets 4 à 7) — conteneur MPEG-4 à pistes AAC ;</li>
 *   <li>Ogg : {@code OggS} en tête — flux Opus ;</li>
 *   <li>MP3 : étiquette {@code ID3} en tête, ou en-tête de trame Layer III valide.</li>
 * </ul>
 * La signature ne suffit pas : chaque format est ensuite analysé en entier pour en mesurer la durée ({@link #mesurer}),
 * et un fichier dont la structure ne suit pas son format est refusé.
 */
public enum FormatAudio {
    M4A("audio/mp4", "m4a", "M4A", new MesureMp4()),
    OGG("audio/ogg", "ogg", "Ogg", new MesureOggOpus()),
    MP3("audio/mpeg", "mp3", "MP3", new MesureMp3());

    private final String typeMime;
    private final String extension;
    private final String nom;
    private final MesureDuree mesure;

    FormatAudio(String typeMime, String extension, String nom, MesureDuree mesure) {
        this.typeMime = typeMime;
        this.extension = extension;
        this.nom = nom;
        this.mesure = mesure;
    }

    /** Le format dont le contenu porte la signature, ou rien si aucun format accepté ne correspond. */
    public static Optional<FormatAudio> detecter(byte[] contenu) {
        if (contenu == null) {
            return Optional.empty();
        }
        if (contenu.length >= 8 && Octets.commencePar(contenu, 4, "ftyp")) {
            return Optional.of(M4A);
        }
        if (Octets.commencePar(contenu, 0, "OggS")) {
            return Optional.of(OGG);
        }
        if (Octets.commencePar(contenu, 0, "ID3") || MesureMp3.commenceParUneTrame(contenu)) {
            return Optional.of(MP3);
        }
        return Optional.empty();
    }

    /** Type MIME du format réel, à annoncer quand l'enregistrement est renvoyé. */
    public String typeMime() {
        return typeMime;
    }

    /** Extension du format réel, sans point. */
    public String extension() {
        return extension;
    }

    /**
     * Durée du contenu, mesurée d'après sa structure.
     *
     * @throws MessageVocalInvalideException si la structure n'est pas celle de ce format
     */
    Duration mesurer(byte[] contenu) {
        try {
            return mesure.mesurer(contenu);
        } catch (AudioIllisible illisible) {
            throw MessageVocalInvalideException.illisible(nom, illisible.getMessage());
        }
    }
}
