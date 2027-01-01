package com.kartier.application.fake;

import com.kartier.application.fake.PagesEnMemoire.Sens;
import com.kartier.application.port.out.LoadDossierKycPort;
import com.kartier.application.port.out.SaveDossierKycPort;
import com.kartier.domain.exception.ConflitKycException;
import com.kartier.domain.model.kyc.DossierKyc;
import com.kartier.domain.model.kyc.StatutKyc;
import com.kartier.domain.model.pagination.Pagination;
import com.kartier.domain.model.pagination.Tranche;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Implémentation en mémoire des ports de persistance des dossiers KYC (substitut LSP de
 * {@code DossierKycPersistenceAdapter}). Elle reproduit le contrat de l'adapter réel, vérifié sur PostgreSQL par
 * {@code DossierKycPersistenceAdapterIT} :
 * <ul>
 *   <li>{@link #enregistrer} n'écrit que si le dossier est encore dans l'état {@code avant} (aucun dossier pour
 *       une première soumission ; sinon même statut et même clé), et lève {@link ConflitKycException} sinon ;</li>
 *   <li>{@link #findByStatut} renvoie le plus ancien soumis d'abord.</li>
 * </ul>
 */
public class InMemoryDossierKycStore implements LoadDossierKycPort, SaveDossierKycPort {

    private final Map<UUID, DossierKyc> dossiers = new LinkedHashMap<>();
    private final List<DossierKyc> enregistrements = new ArrayList<>();
    private RuntimeException echecAuProchainEnregistrement;

    @Override
    public Optional<DossierKyc> findByPrestataireId(UUID prestataireId) {
        return Optional.ofNullable(dossiers.get(prestataireId));
    }

    @Override
    public Tranche<DossierKyc> findByStatut(StatutKyc statut, Pagination pagination) {
        List<DossierKyc> duStatut = dossiers.values().stream().filter(d -> d.getStatut() == statut).toList();
        return PagesEnMemoire.page(duStatut, DossierKyc::getSoumisLe, DossierKyc::getPrestataireId, Sens.CROISSANT, pagination);
    }

    @Override
    public DossierKyc enregistrer(DossierKyc avant, DossierKyc apres) {
        if (echecAuProchainEnregistrement != null) {
            RuntimeException echec = echecAuProchainEnregistrement;
            echecAuProchainEnregistrement = null;
            throw echec;
        }
        if (!avant.getPrestataireId().equals(apres.getPrestataireId())) {
            throw new IllegalArgumentException("avant et après doivent décrire le même dossier");
        }
        DossierKyc enBase = dossiers.get(avant.getPrestataireId());
        boolean conforme = avant.getStatut() == StatutKyc.NOT_SUBMITTED
            ? enBase == null
            : enBase != null && enBase.getStatut() == avant.getStatut()
                && Objects.equals(enBase.getCleDocument(), avant.getCleDocument());
        if (!conforme) {
            // Écriture conditionnelle : le dossier a changé depuis sa lecture.
            throw ConflitKycException.dossierModifie();
        }
        dossiers.put(apres.getPrestataireId(), apres);
        enregistrements.add(apres);
        return apres;
    }

    /** Ajoute un dossier existant sans passer par {@link #enregistrer} (arrange des tests). */
    public void existe(DossierKyc dossier) {
        dossiers.put(dossier.getPrestataireId(), dossier);
    }

    /** Fait échouer le prochain {@link #enregistrer} avec l'exception donnée (modification concurrente). */
    public void echouerAuProchainEnregistrement(RuntimeException echec) {
        this.echecAuProchainEnregistrement = echec;
    }

    /** Dossiers enregistrés par {@link #enregistrer}, dans l'ordre d'appel. */
    public List<DossierKyc> enregistrements() {
        return List.copyOf(enregistrements);
    }
}
