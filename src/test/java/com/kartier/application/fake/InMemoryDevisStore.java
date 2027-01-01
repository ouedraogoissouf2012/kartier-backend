package com.kartier.application.fake;

import com.kartier.application.fake.PagesEnMemoire.Sens;
import com.kartier.application.port.out.LoadDevisPort;
import com.kartier.application.port.out.SaveDevisPort;
import com.kartier.domain.exception.ConflitDevisException;
import com.kartier.domain.model.Devis;
import com.kartier.domain.model.StatutDevis;
import com.kartier.domain.model.pagination.Pagination;
import com.kartier.domain.model.pagination.Tranche;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Implémentation en mémoire des ports de persistance des devis (substitut LSP de
 * {@code DevisPersistenceAdapter}). Elle reproduit le contrat de l'adapter réel, vérifié sur
 * PostgreSQL par {@code DevisPersistenceAdapterIT} :
 * <ul>
 *   <li>{@link #ajouter} attribue l'identifiant et refuse un second devis actif sur la même demande
 *       ({@link ConflitDevisException}, comme l'index unique partiel de V13) ;</li>
 *   <li>{@link #cloturer} n'écrit que si le devis est encore {@code PROPOSE} en base, sinon
 *       {@link ConflitDevisException} (mise à jour conditionnelle de l'adapter) ;</li>
 *   <li>{@link #findByDemandeId} renvoie les devis les plus récents d'abord.</li>
 * </ul>
 */
public class InMemoryDevisStore implements LoadDevisPort, SaveDevisPort {

    private final Map<UUID, Devis> devis = new LinkedHashMap<>();
    private final List<Devis> ajouts = new ArrayList<>();
    private final List<Devis> clotures = new ArrayList<>();
    private RuntimeException echecAuProchainAjout;
    private RuntimeException echecALaProchaineCloture;

    @Override
    public Devis ajouter(Devis nouveau) {
        if (echecAuProchainAjout != null) {
            RuntimeException echec = echecAuProchainAjout;
            echecAuProchainAjout = null;
            throw echec;
        }
        if (nouveau.getId() != null) {
            throw new IllegalArgumentException("un devis ajouté n'a pas encore d'identifiant");
        }
        if (nouveau.getStatut().estActif() && findActifByDemandeId(nouveau.getDemandeId()).isPresent()) {
            // Index unique partiel : un devis actif existe déjà pour cette demande.
            throw ConflitDevisException.autreDevisPropose();
        }
        Devis persiste = nouveau.toBuilder().id(UUID.randomUUID()).build();
        devis.put(persiste.getId(), persiste);
        ajouts.add(persiste);
        return persiste;
    }

    @Override
    public Devis cloturer(Devis clos) {
        if (echecALaProchaineCloture != null) {
            RuntimeException echec = echecALaProchaineCloture;
            echecALaProchaineCloture = null;
            throw echec;
        }
        if (clos.getStatut() == StatutDevis.PROPOSE) {
            throw new IllegalArgumentException("un devis clos ne peut pas avoir le statut PROPOSE");
        }
        Devis enBase = devis.get(clos.getId());
        if (enBase == null || enBase.getStatut() != StatutDevis.PROPOSE) {
            // Mise à jour conditionnelle : le devis n'est plus PROPOSE en base.
            throw ConflitDevisException.devisModifie();
        }
        devis.put(clos.getId(), clos);
        clotures.add(clos);
        return clos;
    }

    @Override
    public Optional<Devis> findById(UUID id) {
        return Optional.ofNullable(devis.get(id));
    }

    @Override
    public Optional<Devis> findActifByDemandeId(UUID demandeId) {
        List<Devis> actifs = devis.values().stream()
            .filter(d -> demandeId.equals(d.getDemandeId()))
            .filter(d -> d.getStatut().estActif())
            .toList();
        if (actifs.size() > 1) {
            throw new IllegalStateException("plusieurs devis actifs pour une demande (l'index unique l'interdit)");
        }
        return actifs.stream().findFirst();
    }

    @Override
    public Tranche<Devis> findByDemandeId(UUID demandeId, Pagination pagination) {
        List<Devis> siens = devis.values().stream().filter(d -> demandeId.equals(d.getDemandeId())).toList();
        return PagesEnMemoire.page(siens, Devis::getProposeLe, Devis::getId, Sens.DECROISSANT, pagination);
    }

    /** Ajoute un devis existant sans passer par {@link #ajouter} (arrange des tests). */
    public void existe(Devis existant) {
        devis.put(existant.getId(), existant);
    }

    /** Fait échouer le prochain {@link #ajouter} avec l'exception donnée. */
    public void echouerAuProchainAjout(RuntimeException echec) {
        this.echecAuProchainAjout = echec;
    }

    /** Fait échouer le prochain {@link #cloturer} avec l'exception donnée. */
    public void echouerALaProchaineCloture(RuntimeException echec) {
        this.echecALaProchaineCloture = echec;
    }

    /** Devis enregistrés par {@link #ajouter}, tels que persistés, dans l'ordre d'appel. */
    public List<Devis> ajouts() {
        return List.copyOf(ajouts);
    }

    /** Devis clos par {@link #cloturer}, dans l'ordre d'appel. */
    public List<Devis> clotures() {
        return List.copyOf(clotures);
    }
}
