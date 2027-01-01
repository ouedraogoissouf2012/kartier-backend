package com.kartier.application.fake;

import com.kartier.application.fake.PagesEnMemoire.Sens;
import com.kartier.application.port.out.LoadActiviteDemandesPort;
import com.kartier.application.port.out.LoadBilanDemandesPort;
import com.kartier.application.port.out.LoadDemandePort;
import com.kartier.application.port.out.LockDemandePort;
import com.kartier.application.port.out.SaveDemandePort;
import com.kartier.domain.model.Demande;
import com.kartier.domain.model.StatutDemande;
import com.kartier.domain.model.matching.ActiviteDemandes;
import com.kartier.domain.model.pagination.Pagination;
import com.kartier.domain.model.pagination.Tranche;
import com.kartier.domain.model.trustscore.BilanDemandes;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Implémentation en mémoire des ports de persistance des demandes (substitut LSP
 * de {@code DemandePersistenceAdapter}, {@code BilanDemandesPersistenceAdapter} et
 * {@code ActiviteDemandesPersistenceAdapter}). Comme l'adapter réel, {@link #save} attribue un identifiant aux demandes
 * qui n'en ont pas ; le bilan et l'activité comptent les demandes actuelles du prestataire, enregistrées ou non par
 * {@link #save} ; l'activité rend une entrée par prestataire demandé, et chaque lot reçu est enregistré (garde contre
 * les lectures une à une, #13). Un seul fil d'exécution : le verrou de {@link #chargerEtVerrouiller} n'a rien à
 * sérialiser, il est seulement enregistré pour être vérifié.
 */
public class InMemoryDemandeStore implements LoadDemandePort, LockDemandePort, SaveDemandePort, LoadBilanDemandesPort,
    LoadActiviteDemandesPort {

    private final Map<UUID, Demande> demandes = new LinkedHashMap<>();
    private final List<Demande> sauvegardes = new ArrayList<>();
    private final List<UUID> verrouillees = new ArrayList<>();
    private final List<Set<UUID>> lotsActivite = new ArrayList<>();
    private RuntimeException echecAuProchainSave;

    @Override
    public Demande save(Demande demande) {
        if (echecAuProchainSave != null) {
            RuntimeException echec = echecAuProchainSave;
            echecAuProchainSave = null;
            throw echec;
        }
        Demande persistee = demande.getId() != null ? demande : copieAvecId(demande, UUID.randomUUID());
        demandes.put(persistee.getId(), persistee);
        sauvegardes.add(demande);
        return persistee;
    }

    @Override
    public Optional<Demande> findById(UUID id) {
        return Optional.ofNullable(demandes.get(id));
    }

    @Override
    public Optional<Demande> chargerEtVerrouiller(UUID id) {
        verrouillees.add(id);
        return findById(id);
    }

    /** Comme la requête réelle : la plus récente d'abord (date de création, puis identifiant), par pages (#32). */
    @Override
    public Tranche<Demande> findByClientId(UUID clientId, Pagination pagination) {
        return PagesEnMemoire.page(duClient(clientId), Demande::getCreatedAt, Demande::getId, Sens.DECROISSANT, pagination);
    }

    @Override
    public Tranche<Demande> findByPrestataireId(UUID prestataireId, Pagination pagination) {
        return PagesEnMemoire.page(adresseesA(prestataireId), Demande::getCreatedAt, Demande::getId, Sens.DECROISSANT,
            pagination);
    }

    /** Toutes les demandes passées par le client, dans l'ordre d'ajout (sources des autres substituts). */
    public List<Demande> duClient(UUID clientId) {
        return demandes.values().stream().filter(d -> clientId.equals(d.getClientId())).toList();
    }

    /** Toutes les demandes adressées au prestataire, dans l'ordre d'ajout (sources des autres substituts). */
    public List<Demande> adresseesA(UUID prestataireId) {
        return demandes.values().stream().filter(d -> prestataireId.equals(d.getPrestataireId())).toList();
    }

    @Override
    public BilanDemandes loadPourPrestataire(UUID prestataireId) {
        List<Demande> siennes = adresseesA(prestataireId);
        return new BilanDemandes(compter(siennes, StatutDemande.TERMINEE), compter(siennes, StatutDemande.ANNULEE));
    }

    @Override
    public Map<UUID, ActiviteDemandes> loadPourPrestataires(Set<UUID> prestataireIds) {
        lotsActivite.add(Set.copyOf(prestataireIds));
        Map<UUID, ActiviteDemandes> parPrestataire = new LinkedHashMap<>();
        for (UUID prestataire : prestataireIds) {
            parPrestataire.put(prestataire, new ActiviteDemandes(
                loadPourPrestataire(prestataire), compter(adresseesA(prestataire), StatutDemande.EN_COURS)));
        }
        return parPrestataire;
    }

    private static long compter(List<Demande> demandes, StatutDemande statut) {
        return demandes.stream().filter(d -> d.getStatut() == statut).count();
    }

    /** Ajoute une demande existante sans passer par {@link #save} (arrange des tests). */
    public void existe(Demande demande) {
        demandes.put(demande.getId(), demande);
    }

    /** Fait échouer le prochain appel à {@link #save} avec l'exception donnée. */
    public void echouerAuProchainSave(RuntimeException echec) {
        this.echecAuProchainSave = echec;
    }

    /** Identifiants reçus par {@link #chargerEtVerrouiller}, dans l'ordre d'appel. */
    public List<UUID> verrouillees() {
        return List.copyOf(verrouillees);
    }

    /** Lots reçus par {@link #loadPourPrestataires}, dans l'ordre d'appel. */
    public List<Set<UUID>> lotsActivite() {
        return List.copyOf(lotsActivite);
    }

    /** Demandes telles que reçues par {@link #save}, dans l'ordre d'appel. */
    public List<Demande> sauvegardes() {
        return List.copyOf(sauvegardes);
    }

    private static Demande copieAvecId(Demande d, UUID id) {
        return Demande.builder()
            .id(id)
            .clientId(d.getClientId())
            .clientNom(d.getClientNom())
            .prestataireId(d.getPrestataireId())
            .prestataireNom(d.getPrestataireNom())
            .categorie(d.getCategorie())
            .titre(d.getTitre())
            .description(d.getDescription())
            .adresse(d.getAdresse())
            .latitude(d.getLatitude())
            .longitude(d.getLongitude())
            .statut(d.getStatut())
            .createdAt(d.getCreatedAt())
            .updatedAt(d.getUpdatedAt())
            .build();
    }
}
