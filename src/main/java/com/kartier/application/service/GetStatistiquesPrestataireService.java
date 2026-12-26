package com.kartier.application.service;

import com.kartier.application.port.in.GetStatistiquesPrestataireUseCase;
import com.kartier.application.port.out.LoadDemandesRecuesParStatutPort;
import com.kartier.domain.model.statistiques.FenetreStatistiques;
import com.kartier.domain.model.statistiques.StatistiquesPrestataire;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;

/**
 * Statistiques du prestataire connecté (#27). La fenêtre finit à l'instant de l'horloge injectée, exprimé à l'heure locale
 * de son fuseau (comme les dates écrites par Hibernate) et tronqué à la microseconde (précision des {@code TIMESTAMP}) ; le
 * relevé est une seule requête d'agrégation ; le calcul appartient au domaine ({@link StatistiquesPrestataire}).
 *
 * <p>Le compte n'est pas relu en base : le use case ne lit que les demandes adressées à l'appelant, il ne peut rien révéler
 * d'autrui, quel que soit son rôle réel (ADR 0007, règle 4 : comme les listes de l'appelant). Le rôle est filtré par le
 * contrôleur ; la révocation des comptes désactivés sur toutes les lectures est l'objet de #29.
 */
@Service
@Transactional(readOnly = true)
public class GetStatistiquesPrestataireService implements GetStatistiquesPrestataireUseCase {

    private final LoadDemandesRecuesParStatutPort loadDemandesRecuesParStatutPort;
    private final Clock horloge;

    public GetStatistiquesPrestataireService(LoadDemandesRecuesParStatutPort loadDemandesRecuesParStatutPort, Clock horloge) {
        this.loadDemandesRecuesParStatutPort = loadDemandesRecuesParStatutPort;
        this.horloge = horloge;
    }

    @Override
    public StatistiquesPrestataire execute(Query query) {
        LocalDateTime maintenant = LocalDateTime.ofInstant(horloge.instant(), horloge.getZone()).truncatedTo(ChronoUnit.MICROS);
        FenetreStatistiques fenetre = FenetreStatistiques.finissantA(query.periode(), maintenant);
        return StatistiquesPrestataire.calculer(fenetre,
            loadDemandesRecuesParStatutPort.loadPourPrestataire(query.prestataireId(), fenetre));
    }
}
