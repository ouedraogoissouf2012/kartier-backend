package com.kartier.application.fake;

import com.kartier.application.fake.PagesEnMemoire.Sens;
import com.kartier.application.port.out.LoadCertificationPort;
import com.kartier.application.port.out.SaveCertificationPort;
import com.kartier.domain.exception.ConflitCertificationException;
import com.kartier.domain.model.certification.Certification;
import com.kartier.domain.model.certification.EvenementCertification;
import com.kartier.domain.model.certification.StatutCertification;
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
 * Implémentation en mémoire des ports de persistance des dossiers de badge (substitut LSP de
 * {@code CertificationPersistenceAdapter}). Elle reproduit le contrat de l'adapter réel, vérifié sur PostgreSQL par
 * {@code CertificationPersistenceAdapterIT} :
 * <ul>
 *   <li>{@link #enregistrer} n'écrit que si le dossier est encore dans l'état {@code avant} (aucun dossier pour une
 *       première demande ; sinon même statut et même date de demande), et lève
 *       {@link ConflitCertificationException} sinon ;</li>
 *   <li>chaque enregistrement ajoute la ligne d'historique de l'état atteint, dans l'ordre ;</li>
 *   <li>{@link #findByStatut} renvoie la demande la plus ancienne d'abord.</li>
 * </ul>
 */
public class InMemoryCertificationStore implements LoadCertificationPort, SaveCertificationPort {

    private final Map<UUID, Certification> dossiers = new LinkedHashMap<>();
    private final Map<UUID, List<EvenementCertification>> historiques = new LinkedHashMap<>();
    private final List<Certification> enregistrements = new ArrayList<>();
    private RuntimeException echecAuProchainEnregistrement;

    @Override
    public Optional<Certification> findByPrestataireId(UUID prestataireId) {
        return Optional.ofNullable(dossiers.get(prestataireId));
    }

    @Override
    public Tranche<Certification> findByStatut(StatutCertification statut, Pagination pagination) {
        List<Certification> duStatut = dossiers.values().stream().filter(c -> c.getStatut() == statut).toList();
        return PagesEnMemoire.page(duStatut, Certification::getDemandeeLe, Certification::getPrestataireId,
            Sens.CROISSANT, pagination);
    }

    @Override
    public List<EvenementCertification> findHistorique(UUID prestataireId) {
        return List.copyOf(historiques.getOrDefault(prestataireId, List.of()));
    }

    @Override
    public Certification enregistrer(Certification avant, Certification apres) {
        if (echecAuProchainEnregistrement != null) {
            RuntimeException echec = echecAuProchainEnregistrement;
            echecAuProchainEnregistrement = null;
            throw echec;
        }
        if (!avant.getPrestataireId().equals(apres.getPrestataireId())) {
            throw new IllegalArgumentException("avant et après doivent décrire le même dossier");
        }
        Certification enBase = dossiers.get(avant.getPrestataireId());
        boolean conforme = avant.getStatut() == StatutCertification.NON_DEMANDEE
            ? enBase == null
            : enBase != null && enBase.getStatut() == avant.getStatut()
                && Objects.equals(enBase.getDemandeeLe(), avant.getDemandeeLe());
        if (!conforme) {
            // Écriture conditionnelle : le dossier a changé depuis sa lecture.
            throw ConflitCertificationException.dossierModifie();
        }
        dossiers.put(apres.getPrestataireId(), apres);
        historiques.computeIfAbsent(apres.getPrestataireId(), id -> new ArrayList<>()).add(apres.evenementCourant());
        enregistrements.add(apres);
        return apres;
    }

    /** Ajoute un dossier existant sans passer par {@link #enregistrer} (arrange des tests). */
    public void existe(Certification certification) {
        dossiers.put(certification.getPrestataireId(), certification);
        if (certification.getStatut().estEnregistre()) {
            historiques.computeIfAbsent(certification.getPrestataireId(), id -> new ArrayList<>())
                .add(certification.evenementCourant());
        }
    }

    /** Fait échouer le prochain {@link #enregistrer} avec l'exception donnée (modification concurrente). */
    public void echouerAuProchainEnregistrement(RuntimeException echec) {
        this.echecAuProchainEnregistrement = echec;
    }

    /** Dossiers enregistrés par {@link #enregistrer}, dans l'ordre d'appel. */
    public List<Certification> enregistrements() {
        return List.copyOf(enregistrements);
    }
}
