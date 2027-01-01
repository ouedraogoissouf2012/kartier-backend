package com.kartier.application.service;

import com.kartier.application.port.in.VerifierSessionUseCase;
import com.kartier.application.port.out.LireEtatComptePort;
import com.kartier.domain.exception.SessionRevoqueeException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Relit l'état du compte en base pour chaque requête authentifiée (#29, ADR 0010), sans cache : une désactivation vaut dès
 * sa validation, pour la requête suivante, sur toutes les instances. Un compte inconnu révoque le jeton comme une autre
 * version : son titulaire n'existe plus.
 */
@Service
@Transactional(readOnly = true)
public class VerifierSessionService implements VerifierSessionUseCase {

    private final LireEtatComptePort lireEtatCompte;

    public VerifierSessionService(LireEtatComptePort lireEtatCompte) {
        this.lireEtatCompte = lireEtatCompte;
    }

    @Override
    public void execute(Query query) {
        lireEtatCompte.etatDe(query.utilisateurId())
            .orElseThrow(SessionRevoqueeException::new)
            .admettre(query.role(), query.versionJetons());
    }
}
