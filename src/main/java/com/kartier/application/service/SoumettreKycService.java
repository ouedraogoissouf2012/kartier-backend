package com.kartier.application.service;

import com.kartier.application.port.in.SoumettreKycUseCase;
import com.kartier.application.port.out.LoadDossierKycPort;
import com.kartier.application.port.out.LoadUserPort;
import com.kartier.application.port.out.SaveDossierKycPort;
import com.kartier.application.port.out.StockageDocumentPort;
import com.kartier.domain.exception.AccesKycRefuseException;
import com.kartier.domain.model.User;
import com.kartier.domain.model.kyc.DocumentKyc;
import com.kartier.domain.model.kyc.DossierKyc;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;

/**
 * Soumission d'une pièce d'identité par un prestataire (#8). Tout est contrôlé avant la première écriture (accès,
 * état du dossier, contenu) ; puis la pièce est stockée, le dossier enregistré, et l'ancienne pièce d'une
 * resoumission effacée.
 *
 * <p>Atomicité : le stockage suit la transaction de ce use case. Si l'enregistrement du dossier échoue (dossier
 * modifié entre-temps), la nouvelle pièce est effacée à l'annulation ; l'ancienne n'est effacée qu'après validation.
 */
@Service
@Transactional
public class SoumettreKycService implements SoumettreKycUseCase {

    private final LoadUserPort loadUserPort;
    private final LoadDossierKycPort loadDossierKycPort;
    private final SaveDossierKycPort saveDossierKycPort;
    private final StockageDocumentPort stockageDocumentPort;
    private final Clock horloge;

    public SoumettreKycService(LoadUserPort loadUserPort, LoadDossierKycPort loadDossierKycPort,
                               SaveDossierKycPort saveDossierKycPort, StockageDocumentPort stockageDocumentPort,
                               Clock horloge) {
        this.loadUserPort = loadUserPort;
        this.loadDossierKycPort = loadDossierKycPort;
        this.saveDossierKycPort = saveDossierKycPort;
        this.stockageDocumentPort = stockageDocumentPort;
        this.horloge = horloge;
    }

    @Override
    public DossierKyc execute(Command command) {
        User prestataire = loadUserPort.findById(command.prestataireId())
            .filter(User::isPrestataire)
            .orElseThrow(AccesKycRefuseException::reserveAuxPrestataires);
        if (!prestataire.isActif()) {
            throw AccesKycRefuseException.compteDesactive();
        }
        DossierKyc actuel = loadDossierKycPort.findByPrestataireId(prestataire.getId())
            .orElseGet(() -> DossierKyc.nonSoumis(prestataire.getId()));
        actuel.exigerSoumissionPossible();
        DocumentKyc document = DocumentKyc.depuis(command.contenu());

        String cle = stockageDocumentPort.enregistrer(document.contenu());
        DossierKyc soumis = actuel.soumettre(cle, document.type(), LocalDateTime.now(horloge));
        DossierKyc enregistre = saveDossierKycPort.enregistrer(actuel, soumis);

        if (actuel.aUnDocument()) {
            stockageDocumentPort.supprimer(actuel.getCleDocument());
        }
        return enregistre;
    }
}
