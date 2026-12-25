package com.kartier.infrastructure.stockage;

import com.kartier.application.port.out.StockageDocumentPort;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.nio.file.Path;

/**
 * Coffre des pièces d'identité sur le système de fichiers local (#8) : un {@link CoffreFichiersChiffres} dans
 * {@code KARTIER_KYC_REPERTOIRE}, chiffré avec la clé {@code KARTIER_KYC_CLE_CHIFFREMENT} elle-même.
 *
 * <p>Emplacement, noms, chiffrement, droits et lien aux transactions : voir {@link CoffreFichiersChiffres}.
 */
@Component
public class StockageDocumentFichierLocal implements StockageDocumentPort {

    private final CoffreFichiersChiffres coffre;

    /** Configuration de l'application : les deux valeurs sont validées ici, donc au démarrage. */
    @Autowired
    public StockageDocumentFichierLocal(@Value("${kartier.kyc.repertoire:}") String repertoire,
                                        @Value("${kartier.kyc.cle-chiffrement:}") String cleChiffrement) {
        this(repertoireConfigure(repertoire), new ChiffrementDocument(CleChiffrementDocument.depuis(cleChiffrement)));
    }

    StockageDocumentFichierLocal(Path repertoire, ChiffrementDocument chiffrement) {
        this.coffre = new CoffreFichiersChiffres(repertoire, chiffrement, "pièces d'identité");
    }

    @Override
    public String enregistrer(byte[] contenu) {
        return coffre.enregistrer(contenu);
    }

    @Override
    public byte[] lire(String cle) {
        return coffre.lire(cle);
    }

    @Override
    public void supprimer(String cle) {
        coffre.supprimer(cle);
    }

    static Path repertoireConfigure(String valeur) {
        return CoffreFichiersChiffres.cheminAbsolu(valeur, "KARTIER_KYC_REPERTOIRE",
            "KARTIER_KYC_REPERTOIRE manquant : chemin absolu du répertoire des pièces d'identité, hors de tout dossier "
                + "servi par un serveur web");
    }
}
