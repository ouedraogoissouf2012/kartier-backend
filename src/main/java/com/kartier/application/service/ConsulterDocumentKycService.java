package com.kartier.application.service;

import com.kartier.application.port.in.ConsulterDocumentKycUseCase;
import com.kartier.application.port.out.JournalAccesKycPort;
import com.kartier.application.port.out.LoadDossierKycPort;
import com.kartier.application.port.out.LoadUserPort;
import com.kartier.application.port.out.StockageDocumentPort;
import com.kartier.domain.exception.AccesKycRefuseException;
import com.kartier.domain.exception.DossierKycIntrouvableException;
import com.kartier.domain.model.User;
import com.kartier.domain.model.kyc.DocumentKyc;
import com.kartier.domain.model.kyc.DossierKyc;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Lecture d'une pièce d'identité par un administrateur actif (#8), vérifié en base. Personne d'autre ne relit une
 * pièce par l'API, pas même le prestataire concerné : il connaît son statut, pas besoin de réexposer le document.
 * Chaque lecture réussie est journalisée.
 */
@Service
@Transactional(readOnly = true)
public class ConsulterDocumentKycService implements ConsulterDocumentKycUseCase {

    private final LoadUserPort loadUserPort;
    private final LoadDossierKycPort loadDossierKycPort;
    private final StockageDocumentPort stockageDocumentPort;
    private final JournalAccesKycPort journalAccesKycPort;

    public ConsulterDocumentKycService(LoadUserPort loadUserPort, LoadDossierKycPort loadDossierKycPort,
                                       StockageDocumentPort stockageDocumentPort, JournalAccesKycPort journalAccesKycPort) {
        this.loadUserPort = loadUserPort;
        this.loadDossierKycPort = loadDossierKycPort;
        this.stockageDocumentPort = stockageDocumentPort;
        this.journalAccesKycPort = journalAccesKycPort;
    }

    @Override
    public DocumentKyc execute(Query query) {
        loadUserPort.findById(query.adminId())
            .filter(User::isAdmin)
            .filter(User::isActif)
            .orElseThrow(AccesKycRefuseException::reserveAuxAdministrateurs);
        DossierKyc dossier = loadDossierKycPort.findByPrestataireId(query.prestataireId())
            .filter(DossierKyc::aUnDocument)
            .orElseThrow(DossierKycIntrouvableException::new);

        DocumentKyc document = DocumentKyc.relu(stockageDocumentPort.lire(dossier.getCleDocument()), dossier.getTypeDocument());
        journalAccesKycPort.documentConsulte(query.adminId(), dossier.getPrestataireId());
        return document;
    }
}
