package com.kartier.web.dto.response;

import com.kartier.domain.model.CategorieService;
import com.kartier.domain.model.ServiceOffert;
import com.kartier.domain.model.matching.CriteresMatching;
import com.kartier.domain.model.matching.MetriqueMatching;
import com.kartier.domain.model.matching.ResultatMetriqueMatching;
import com.kartier.domain.model.matching.ServiceClasse;
import com.kartier.domain.model.matching.StatutMetriqueMatching;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * Un résultat de {@code GET /api/v1/services/search} (#13). Les treize premiers champs sont ceux de
 * {@link ServiceOffertResponse}, à l'identique ({@code ServiceTrouveResponseTest}) : un client d'avant #13 les lit sans
 * changement, et reçoit simplement les services dans un meilleur ordre.
 *
 * @param scoreMatching score de matching, de 0 à 100 au dixième : il ordonne les résultats (le plus haut d'abord ; à
 *                      égalité, le plus proche ; puis par identifiant)
 * @param detailMatching ce qui explique le score (infobulle du mobile)
 */
public record ServiceTrouveResponse(
    UUID id,
    UUID prestataireId,
    String prestataireNom,
    String prestatairePhotoUrl,
    Double prestataireLatitude,
    Double prestataireLongitude,
    CategorieService categorie,
    String titre,
    String description,
    Long tarif,
    boolean disponible,
    Double distanceKm,
    boolean prestataireVerifie,
    BigDecimal scoreMatching,
    DetailMatching detailMatching
) {

    /**
     * @param rayonKm         rayon de la recherche, de plus de 0 à 50 km (5 si la requête n'en donnait pas)
     * @param trustScore      Trust Score du prestataire (0 à 100) ; {@code null} s'il n'est pas calculé, faute
     *                        d'historique : la métrique vaut alors la valeur neutre 50
     * @param demandesEnCours demandes du prestataire en cours, tous clients confondus
     * @param collaborations  demandes terminées entre l'utilisateur qui cherche et ce prestataire, hors celles qu'il a
     *                        notées 1 ou 2
     * @param metriques       les quatre métriques, dans l'ordre de la formule
     */
    public record DetailMatching(
        double rayonKm,
        Integer trustScore,
        long demandesEnCours,
        long collaborations,
        List<Metrique> metriques
    ) {
    }

    /**
     * @param code   DISTANCE, TRUST_SCORE, DISPONIBILITE ou HISTORIQUE
     * @param poids  poids dans le score, en points (35, 25, 20, 20)
     * @param valeur valeur normalisée, de 0 à 100 au dixième ; la contribution au score vaut poids × valeur / 100
     * @param statut MESUREE, ou NEUTRE (Trust Score non calculé, valeur 50)
     */
    public record Metrique(MetriqueMatching code, int poids, BigDecimal valeur, StatutMetriqueMatching statut) {

        static Metrique from(ResultatMetriqueMatching resultat) {
            return new Metrique(resultat.metrique(), resultat.metrique().poids(), resultat.valeur(), resultat.statut());
        }
    }

    public static ServiceTrouveResponse from(ServiceClasse classe) {
        ServiceOffert s = classe.service();
        CriteresMatching criteres = classe.criteres();
        return new ServiceTrouveResponse(
            s.getId(),
            s.getPrestataireId(),
            s.getPrestataireNom(),
            s.getPrestatairePhotoUrl(),
            s.getPrestataireLatitude(),
            s.getPrestataireLongitude(),
            s.getCategorie(),
            s.getTitre(),
            s.getDescription(),
            TarifHttp.francsCfa(s.getTarif()),
            s.isDisponible(),
            s.getDistanceKm(),
            s.isPrestataireVerifie(),
            classe.score().score(),
            new DetailMatching(
                criteres.rayon().km(),
                criteres.trustScore().score(),
                criteres.demandesEnCours(),
                criteres.collaborations(),
                classe.score().metriques().stream().map(Metrique::from).toList()));
    }
}
