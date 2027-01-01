package com.kartier.application.fake;

import com.kartier.application.fake.PagesEnMemoire.Sens;
import com.kartier.application.port.out.LoadLitigePort;
import com.kartier.application.port.out.SaveLitigePort;
import com.kartier.domain.exception.ConflitLitigeException;
import com.kartier.domain.exception.ConflitLitigeException.Motif;
import com.kartier.domain.model.litige.Litige;
import com.kartier.domain.model.litige.StatutLitige;
import com.kartier.domain.model.pagination.Pagination;
import com.kartier.domain.model.pagination.Tranche;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Implémentation en mémoire des ports de persistance des litiges (substitut LSP de {@code LitigePersistenceAdapter}).
 * Elle reproduit le contrat de l'adapter réel, vérifié sur PostgreSQL par {@code LitigePersistenceAdapterIT} :
 * <ul>
 *   <li>{@link #ajouter} attribue l'identifiant et refuse un second litige non retiré sur la même demande, ou un
 *       second litige du même auteur (index uniques de V19) ;</li>
 *   <li>{@link #enregistrer} n'écrit que si le litige est encore au statut de {@code avant} (mise à jour
 *       conditionnelle) ;</li>
 *   <li>{@link #findByDemandeId} : le plus récent d'abord ; {@link #findByStatutIn} : le plus ancien d'abord.</li>
 * </ul>
 */
public class InMemoryLitigeStore implements LoadLitigePort, SaveLitigePort {

    private final Map<UUID, Litige> litiges = new LinkedHashMap<>();
    private final List<Litige> ajouts = new ArrayList<>();
    private final List<Litige> enregistrements = new ArrayList<>();

    @Override
    public Litige ajouter(Litige nouveau) {
        if (nouveau.getId() != null) {
            throw new IllegalArgumentException("un litige ajouté n'a pas encore d'identifiant");
        }
        boolean occupee = litiges.values().stream().anyMatch(l -> l.getDemandeId().equals(nouveau.getDemandeId())
            && l.getStatut().occupeLaDemande() && nouveau.getStatut().occupeLaDemande());
        boolean memeAuteur = litiges.values().stream().anyMatch(l -> l.getDemandeId().equals(nouveau.getDemandeId())
            && l.getAuteurId().equals(nouveau.getAuteurId()));
        if (occupee || memeAuteur) {
            throw new ConflitLitigeException(Motif.MODIFICATION_CONCURRENTE, "index unique de V19");
        }
        Litige persiste = nouveau.toBuilder().id(UUID.randomUUID()).build();
        litiges.put(persiste.getId(), persiste);
        ajouts.add(persiste);
        return persiste;
    }

    @Override
    public Litige enregistrer(Litige avant, Litige apres) {
        if (!avant.getId().equals(apres.getId())) {
            throw new IllegalArgumentException("une transition porte sur un seul litige");
        }
        Litige enBase = litiges.get(avant.getId());
        if (enBase == null || enBase.getStatut() != avant.getStatut()) {
            throw new ConflitLitigeException(Motif.MODIFICATION_CONCURRENTE, "mise à jour conditionnelle : statut changé en base");
        }
        litiges.put(apres.getId(), apres);
        enregistrements.add(apres);
        return apres;
    }

    @Override
    public Optional<Litige> findById(UUID id) {
        return Optional.ofNullable(litiges.get(id));
    }

    @Override
    public List<Litige> findByDemandeId(UUID demandeId) {
        return litiges.values().stream()
            .filter(l -> demandeId.equals(l.getDemandeId()))
            .sorted(Comparator.comparing(Litige::getOuvertLe).reversed())
            .toList();
    }

    @Override
    public Tranche<Litige> findByStatutIn(Set<StatutLitige> statuts, Pagination pagination) {
        List<Litige> retenus = litiges.values().stream().filter(l -> statuts.contains(l.getStatut())).toList();
        return PagesEnMemoire.page(retenus, Litige::getOuvertLe, Litige::getId, Sens.CROISSANT, pagination);
    }

    /** Ajoute un litige existant sans passer par {@link #ajouter} (arrange des tests). */
    public void existe(Litige litige) {
        litiges.put(litige.getId(), litige);
    }

    /** Remplace l'état en base, comme le ferait une requête concurrente. */
    public void modifieEnBase(Litige litige) {
        litiges.put(litige.getId(), litige);
    }

    /** Tous les litiges en base, dans l'ordre d'insertion. */
    public List<Litige> tous() {
        return List.copyOf(litiges.values());
    }

    /** Litiges enregistrés par {@link #ajouter}, tels que persistés, dans l'ordre d'appel. */
    public List<Litige> ajouts() {
        return List.copyOf(ajouts);
    }

    /** Litiges enregistrés par {@link #enregistrer}, dans l'ordre d'appel. */
    public List<Litige> enregistrements() {
        return List.copyOf(enregistrements);
    }
}
