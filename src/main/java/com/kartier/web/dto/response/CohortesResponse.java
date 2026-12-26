package com.kartier.web.dto.response;

import com.kartier.domain.model.cohorte.Cohorte;
import com.kartier.domain.model.cohorte.JalonRetention;
import com.kartier.domain.model.cohorte.Retention;
import com.kartier.domain.model.cohorte.RetentionCohortes;
import com.kartier.domain.model.cohorte.SegmentCohorte;
import com.kartier.domain.model.cohorte.StatutRetention;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;

/**
 * Rétention des cohortes mensuelles d'inscrits (#17). Des comptes seulement : aucun identifiant ni aucune donnée de
 * personne. Dates : heure locale du serveur, sans fuseau, comme le reste de l'API. Définitions : ADR 0006.
 *
 * <p>Les noms des types imbriqués sont propres à cette réponse : le schéma OpenAPI nomme chaque type par son nom simple.
 *
 * @param depuis        premier mois d'inscription, {@code AAAA-MM}
 * @param jusqua        dernier mois d'inscription, {@code AAAA-MM}
 * @param calculeLe     instant du calcul : fixe ce qui est observable
 * @param valableJusqua instant jusqu'auquel ce calcul est servi par le cache (exclu) ; une heure après le calcul
 * @param regles        fenêtres d'activité des jalons
 * @param cohortes      une cohorte par mois de la plage, du plus ancien au plus récent, même sans inscrit
 */
public record CohortesResponse(
    String depuis,
    String jusqua,
    LocalDateTime calculeLe,
    LocalDateTime valableJusqua,
    ReglesRetention regles,
    List<CohorteMensuelle> cohortes
) {

    /**
     * @param fenetreActiviteJours durée de la fenêtre d'activité de chaque jalon, en jours (30)
     * @param jalons               fenêtre de chaque jalon, en jours après l'inscription
     */
    public record ReglesRetention(int fenetreActiviteJours, List<FenetreJalon> jalons) {
        static final ReglesRetention ACTUELLES = new ReglesRetention(JalonRetention.FENETRE_JOURS,
            Arrays.stream(JalonRetention.values()).map(FenetreJalon::from).toList());
    }

    /**
     * Actif au jalon = au moins une interaction dans [inscription + {@code debutJours}, inscription + {@code finJours}[.
     *
     * @param jalon      {@code J30}, {@code J60} ou {@code J90}
     * @param debutJours début de la fenêtre, en jours après l'inscription (inclus)
     * @param finJours   fin de la fenêtre, en jours après l'inscription (exclue)
     */
    public record FenetreJalon(JalonRetention jalon, int debutJours, int finJours) {
        static FenetreJalon from(JalonRetention jalon) {
            return new FenetreJalon(jalon, jalon.debutFenetreJours(), jalon.finFenetreJours());
        }
    }

    /**
     * @param mois         mois d'inscription, {@code AAAA-MM}
     * @param ensemble     clients et prestataires ensemble (taux de la somme des effectifs, pas moyenne des taux)
     * @param clients      les inscrits clients
     * @param prestataires les inscrits prestataires
     */
    public record CohorteMensuelle(String mois, SegmentInscrits ensemble, SegmentInscrits clients, SegmentInscrits prestataires) {
        static CohorteMensuelle from(Cohorte cohorte) {
            return new CohorteMensuelle(cohorte.mois().toString(), SegmentInscrits.from(cohorte.ensemble()),
                SegmentInscrits.from(cohorte.clients()), SegmentInscrits.from(cohorte.prestataires()));
        }
    }

    /**
     * @param inscrits  inscrits du mois dans ce segment, comptes désactivés compris
     * @param retention une mesure par jalon : J30, J60, J90
     */
    public record SegmentInscrits(long inscrits, List<RetentionJalon> retention) {
        static SegmentInscrits from(SegmentCohorte segment) {
            return new SegmentInscrits(segment.inscrits(), segment.retention().stream().map(RetentionJalon::from).toList());
        }
    }

    /**
     * @param jalon        {@code J30}, {@code J60} ou {@code J90}
     * @param statut       {@code MESUREE} ; {@code EN_COURS} tant que la fenêtre d'un inscrit du mois reste ouverte ;
     *                     {@code SANS_INSCRIT} si le segment est vide
     * @param observableLe instant à partir duquel le jalon est mesurable pour tout le mois (1er du mois suivant + N jours)
     * @param actifs       inscrits actifs dans la fenêtre ; {@code null} sauf {@code MESUREE}
     * @param taux         part des actifs parmi les inscrits, en %, au dixième ; {@code null} sauf {@code MESUREE}
     */
    public record RetentionJalon(JalonRetention jalon, StatutRetention statut, LocalDateTime observableLe, Long actifs,
                                 BigDecimal taux) {
        static RetentionJalon from(Retention retention) {
            return new RetentionJalon(retention.jalon(), retention.statut(), retention.observableLe(), retention.actifs(),
                retention.taux());
        }
    }

    public static CohortesResponse from(RetentionCohortes retention) {
        return new CohortesResponse(
            retention.plage().depuis().toString(),
            retention.plage().jusqua().toString(),
            retention.calculeLe(),
            retention.valableJusqua(),
            ReglesRetention.ACTUELLES,
            retention.cohortes().stream().map(CohorteMensuelle::from).toList());
    }
}
