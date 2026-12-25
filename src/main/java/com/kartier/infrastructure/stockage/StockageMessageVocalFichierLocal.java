package com.kartier.infrastructure.stockage;

import com.kartier.application.port.out.StockageMessageVocalPort;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;

/**
 * Coffre des messages vocaux sur le système de fichiers local (#12) : un {@link CoffreFichiersChiffres} séparé de
 * celui des pièces d'identité, sans nouvelle variable obligatoire.
 *
 * <ul>
 *   <li><b>Emplacement</b> : {@code KARTIER_AUDIO_REPERTOIRE} (chemin absolu) s'il est fourni ; sinon le
 *       sous-répertoire {@code messages-vocaux} de {@code KARTIER_KYC_REPERTOIRE}, déjà monté sur un volume
 *       persistant et déjà interdit aux autres comptes ;</li>
 *   <li><b>Clé</b> : dérivée de {@code KARTIER_KYC_CLE_CHIFFREMENT} par HKDF-SHA256 (RFC 5869) avec un contexte propre
 *       aux messages vocaux. Les deux coffres ont ainsi des clés distinctes : un fichier de l'un ne se déchiffre pas
 *       dans l'autre, et la clé des pièces d'identité n'est jamais employée pour autre chose. Perdre la clé maîtresse
 *       rend les deux illisibles.</li>
 * </ul>
 * Emplacement, noms, chiffrement, droits et lien aux transactions : voir {@link CoffreFichiersChiffres}.
 */
@Component
public class StockageMessageVocalFichierLocal implements StockageMessageVocalPort {

    static final String SOUS_REPERTOIRE_PAR_DEFAUT = "messages-vocaux";

    private static final String REPERTOIRES_MANQUANTS = "KARTIER_AUDIO_REPERTOIRE et KARTIER_KYC_REPERTOIRE manquants : "
        + "les messages vocaux sont stockés dans KARTIER_AUDIO_REPERTOIRE, ou à défaut dans le sous-répertoire « "
        + SOUS_REPERTOIRE_PAR_DEFAUT + " » de KARTIER_KYC_REPERTOIRE (chemins absolus)";

    /** Contexte HKDF : le changer rendrait illisibles tous les messages vocaux déjà stockés. */
    private static final byte[] CONTEXTE_DE_DERIVATION =
        "kartier/messages-vocaux/aes-256-gcm/v1".getBytes(StandardCharsets.US_ASCII);

    private final CoffreFichiersChiffres coffre;

    /** Configuration de l'application : validée ici, donc au démarrage. */
    @Autowired
    public StockageMessageVocalFichierLocal(@Value("${kartier.audio.repertoire:}") String repertoire,
                                            @Value("${kartier.kyc.repertoire:}") String repertoireKyc,
                                            @Value("${kartier.kyc.cle-chiffrement:}") String cleMaitresse) {
        this(repertoire(repertoire, repertoireKyc),
            new ChiffrementDocument(cleDerivee(CleChiffrementDocument.depuis(cleMaitresse))));
    }

    StockageMessageVocalFichierLocal(Path repertoire, ChiffrementDocument chiffrement) {
        this.coffre = new CoffreFichiersChiffres(repertoire, chiffrement, "messages vocaux");
    }

    @Override
    public String enregistrer(byte[] contenu) {
        return coffre.enregistrer(contenu);
    }

    @Override
    public byte[] lire(String cle) {
        return coffre.lire(cle);
    }

    /** Clé AES-256 des messages vocaux, dérivée de la clé maîtresse. */
    static byte[] cleDerivee(byte[] cleMaitresse) {
        return DerivationCle.hkdfSha256(cleMaitresse, null, CONTEXTE_DE_DERIVATION, ChiffrementDocument.TAILLE_CLE_OCTETS);
    }

    private static Path repertoire(String repertoireAudio, String repertoireKyc) {
        if (repertoireAudio != null && !repertoireAudio.isBlank()) {
            return CoffreFichiersChiffres.cheminAbsolu(repertoireAudio, "KARTIER_AUDIO_REPERTOIRE", REPERTOIRES_MANQUANTS);
        }
        return CoffreFichiersChiffres.cheminAbsolu(repertoireKyc, "KARTIER_KYC_REPERTOIRE", REPERTOIRES_MANQUANTS)
            .resolve(SOUS_REPERTOIRE_PAR_DEFAUT);
    }
}
