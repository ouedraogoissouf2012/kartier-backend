package com.kartier.application.fake;

import com.kartier.application.port.out.LoadSequestrePort;
import com.kartier.application.port.out.SaveSequestrePort;
import com.kartier.domain.exception.ConflitSequestreException;
import com.kartier.domain.exception.ConflitSequestreException.Motif;
import com.kartier.domain.model.sequestre.Sequestre;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Implémentation en mémoire des ports de persistance des séquestres (substitut LSP de
 * {@code SequestrePersistenceAdapter}). Elle reproduit le contrat de l'adapter réel, vérifié sur PostgreSQL par
 * {@code SequestrePersistenceAdapterIT} :
 * <ul>
 *   <li>{@link #ouvrir} attribue l'identifiant et refuse un second séquestre sur la même demande ou le même devis
 *       (contraintes d'unicité de V23) ;</li>
 *   <li>{@link #enregistrer} n'écrit que si le séquestre est encore, en base, au statut et au règlement de {@code avant}
 *       (mise à jour conditionnelle), et refuse une référence d'encaissement déjà portée par un autre séquestre.</li>
 * </ul>
 * Les présélections de la tâche planifiée (jointures sur les demandes et les litiges) sont réglées par le test
 * ({@link #aRegulariser}, {@link #reglementsATransmettre}) ; leurs paramètres sont enregistrés pour être vérifiés.
 */
public class InMemorySequestreStore implements LoadSequestrePort, SaveSequestrePort {

    private final Map<UUID, Sequestre> sequestres = new LinkedHashMap<>();
    private final List<Sequestre> ouvertures = new ArrayList<>();
    private final List<Sequestre> enregistrements = new ArrayList<>();
    private final List<Selection> selections = new ArrayList<>();
    private List<UUID> aRegulariser = List.of();
    private List<UUID> reglementsATransmettre = List.of();
    private RuntimeException echecAuProchainEnregistrement;

    /** Paramètres reçus par une présélection : {@code clotureAuPlusTard} vaut {@code null} pour les règlements. */
    public record Selection(LocalDateTime clotureAuPlusTard, int limite) {}

    @Override
    public Sequestre ouvrir(Sequestre nouveau) {
        if (nouveau.getId() != null) {
            throw new IllegalArgumentException("un séquestre ouvert n'a pas encore d'identifiant");
        }
        boolean existe = sequestres.values().stream().anyMatch(s -> s.getDemandeId().equals(nouveau.getDemandeId())
            || s.getDevisId().equals(nouveau.getDevisId()));
        if (existe) {
            throw new ConflitSequestreException(Motif.SEQUESTRE_EXISTANT, "contraintes d'unicité de V23");
        }
        Sequestre persiste = nouveau.toBuilder().id(UUID.randomUUID()).build();
        sequestres.put(persiste.getId(), persiste);
        ouvertures.add(persiste);
        return persiste;
    }

    @Override
    public Sequestre enregistrer(Sequestre avant, Sequestre apres) {
        if (echecAuProchainEnregistrement != null) {
            RuntimeException echec = echecAuProchainEnregistrement;
            echecAuProchainEnregistrement = null;
            throw echec;
        }
        if (avant.getId() == null || !avant.getId().equals(apres.getId())) {
            throw new IllegalArgumentException("une transition porte sur un seul séquestre enregistré");
        }
        Sequestre enBase = sequestres.get(avant.getId());
        if (enBase == null || enBase.getStatut() != avant.getStatut() || enBase.getReglement() != avant.getReglement()) {
            throw new ConflitSequestreException(Motif.MODIFICATION_CONCURRENTE, "mise à jour conditionnelle : séquestre changé en base");
        }
        boolean referencePrise = apres.getReferenceEncaissement() != null && sequestres.values().stream()
            .anyMatch(s -> !s.getId().equals(apres.getId())
                && Objects.equals(s.getReferenceEncaissement(), apres.getReferenceEncaissement()));
        if (referencePrise) {
            throw new ConflitSequestreException(Motif.ENCAISSEMENT_EN_DOUBLE, "unicité de reference_encaissement");
        }
        sequestres.put(apres.getId(), apres);
        enregistrements.add(apres);
        return apres;
    }

    @Override
    public Optional<Sequestre> findById(UUID id) {
        return Optional.ofNullable(sequestres.get(id));
    }

    @Override
    public Optional<Sequestre> findByDemandeId(UUID demandeId) {
        return sequestres.values().stream().filter(s -> s.getDemandeId().equals(demandeId)).findFirst();
    }

    @Override
    public Optional<UUID> findDemandeIdDe(UUID sequestreId) {
        return findById(sequestreId).map(Sequestre::getDemandeId);
    }

    @Override
    public List<UUID> findIdsARegulariser(LocalDateTime clotureAuPlusTard, int limite) {
        selections.add(new Selection(clotureAuPlusTard, limite));
        return aRegulariser.stream().limit(limite).toList();
    }

    @Override
    public List<UUID> findIdsReglementATransmettre(int limite) {
        selections.add(new Selection(null, limite));
        return reglementsATransmettre.stream().limit(limite).toList();
    }

    /** Ajoute un séquestre existant sans passer par {@link #ouvrir} (arrange des tests). */
    public void existe(Sequestre sequestre) {
        sequestres.put(sequestre.getId(), sequestre);
    }

    /** Remplace l'état en base, comme le ferait une opération concurrente. */
    public void modifieEnBase(Sequestre sequestre) {
        sequestres.put(sequestre.getId(), sequestre);
    }

    /** Résultat des présélections suivantes de la tâche planifiée. */
    public void aRegulariser(List<UUID> ids) {
        this.aRegulariser = List.copyOf(ids);
    }

    public void reglementsATransmettre(List<UUID> ids) {
        this.reglementsATransmettre = List.copyOf(ids);
    }

    /** Fait échouer le prochain {@link #enregistrer} avec l'exception donnée. */
    public void echouerAuProchainEnregistrement(RuntimeException echec) {
        this.echecAuProchainEnregistrement = echec;
    }

    /** Séquestres ouverts par {@link #ouvrir}, tels que persistés, dans l'ordre d'appel. */
    public List<Sequestre> ouvertures() {
        return List.copyOf(ouvertures);
    }

    /** Séquestres enregistrés par {@link #enregistrer}, dans l'ordre d'appel. */
    public List<Sequestre> enregistrements() {
        return List.copyOf(enregistrements);
    }

    /** Paramètres reçus par les présélections, dans l'ordre d'appel. */
    public List<Selection> selections() {
        return List.copyOf(selections);
    }
}
