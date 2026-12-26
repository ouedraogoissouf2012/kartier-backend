package com.kartier.domain.model.statistiques;

import com.kartier.domain.model.ParticipantDemande;
import com.kartier.domain.model.StatutDemande;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static com.kartier.domain.model.StatutDemande.ANNULEE;
import static com.kartier.domain.model.StatutDemande.EN_COURS;
import static com.kartier.domain.model.StatutDemande.OUVERTE;
import static com.kartier.domain.model.StatutDemande.TERMINEE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Statistiques d'un prestataire (#27) : chaque chiffre porte sur les demandes qui lui ont été adressées et qu'il a reçues
 * pendant la fenêtre, chacune dans son statut au moment du calcul.
 */
class StatistiquesPrestataireTest {

    private static final FenetreStatistiques FENETRE =
        FenetreStatistiques.finissantA(PeriodeStatistiques.TRENTE_JOURS, LocalDateTime.of(2026, 12, 26, 10, 0));

    @Test
    @DisplayName("chaque statut a son compteur ; total = somme des quatre ; acceptées = en cours + terminées")
    void chaqueStatutASonCompteur() {
        // Un nombre différent par statut : lire la mauvaise ligne changerait le résultat.
        StatistiquesPrestataire stats = calculer(
            ligne(OUVERTE, 2), ligne(EN_COURS, 3), ligne(TERMINEE, 11), ligne(ANNULEE, 1));

        assertThat(stats.demandesEnAttente()).isEqualTo(2);
        assertThat(stats.demandesEnCours()).isEqualTo(3);
        assertThat(stats.demandesTerminees()).isEqualTo(11);
        assertThat(stats.demandesAnnulees()).isEqualTo(1);
        assertThat(stats.totalDemandes()).isEqualTo(17);
        assertThat(stats.demandesAcceptees()).isEqualTo(14);
        assertThat(stats.tauxAcceptation()).hasValue(93);
    }

    @Test
    @DisplayName("l'ordre des lignes du relevé ne change rien")
    void ordreIndifferent() {
        assertThat(calculer(ligne(ANNULEE, 1), ligne(TERMINEE, 11), ligne(OUVERTE, 2), ligne(EN_COURS, 3)))
            .isEqualTo(calculer(ligne(OUVERTE, 2), ligne(EN_COURS, 3), ligne(TERMINEE, 11), ligne(ANNULEE, 1)));
    }

    @Test
    @DisplayName("un statut absent du relevé (aucune demande dans ce statut) vaut zéro")
    void statutAbsentVautZero() {
        StatistiquesPrestataire stats = calculer(ligne(TERMINEE, 4));

        assertThat(stats.demandesEnAttente()).isZero();
        assertThat(stats.demandesEnCours()).isZero();
        assertThat(stats.demandesTerminees()).isEqualTo(4);
        assertThat(stats.demandesAnnulees()).isZero();
        assertThat(stats.totalDemandes()).isEqualTo(4);
        assertThat(stats.demandesAcceptees()).isEqualTo(4);
        assertThat(stats.montantDevisAcceptesXof()).isZero();
    }

    @Test
    @DisplayName("aucune demande : tout à zéro, taux d'acceptation absent (et non 0 %)")
    void aucuneDemande() {
        StatistiquesPrestataire stats = calculer();

        assertThat(stats.totalDemandes()).isZero();
        assertThat(stats.demandesAcceptees()).isZero();
        assertThat(stats.montantDevisAcceptesXof()).isZero();
        assertThat(stats.tauxAcceptation()).isEmpty();
    }

    @ParameterizedTest(name = "en cours {0}, terminées {1}, annulées {2} : {3} %")
    @CsvSource({
        "0, 2, 1, 66",      // 66,67 % : arrondi vers le bas
        "1, 1, 1, 66",      // une demande en cours compte comme acceptée
        "2, 0, 1, 66",
        "0, 1, 2, 33",
        "0, 199, 1, 99",    // 99,5 % : jamais 100 % tant qu'une demande a été annulée
        "0, 1, 199, 0",     // 0,5 % : arrondi vers le bas
        "1, 0, 0, 100",
        "0, 3, 0, 100",
        "0, 0, 3, 0",
        "1, 2, 1, 75"
    })
    @DisplayName("taux d'acceptation = acceptées / (acceptées + annulées), en pourcentage entier arrondi vers le bas")
    void taux(long enCours, long terminees, long annulees, int attendu) {
        List<DemandesParStatut> releve = new ArrayList<>();
        if (enCours > 0) releve.add(ligne(EN_COURS, enCours));
        if (terminees > 0) releve.add(ligne(TERMINEE, terminees));
        if (annulees > 0) releve.add(ligne(ANNULEE, annulees));

        assertThat(StatistiquesPrestataire.calculer(FENETRE, releve).tauxAcceptation()).hasValue(attendu);
    }

    @Test
    @DisplayName("les demandes en attente n'entrent pas dans le taux : elles n'ont pas encore reçu de réponse")
    void enAttenteHorsDuTaux() {
        assertThat(calculer(ligne(OUVERTE, 5), ligne(TERMINEE, 1)).tauxAcceptation()).hasValue(100);
        assertThat(calculer(ligne(OUVERTE, 5), ligne(ANNULEE, 1)).tauxAcceptation()).hasValue(0);
        assertThat(calculer(ligne(OUVERTE, 5)).tauxAcceptation()).isEmpty();
    }

    @Test
    @DisplayName("montant des devis acceptés : demandes en attente, en cours et terminées ; jamais celles qui ont été annulées")
    void montantHorsAnnulees() {
        // Un montant différent par statut (puissances de deux) : toute inclusion ou exclusion fautive se voit.
        StatistiquesPrestataire stats = calculer(
            new DemandesParStatut(OUVERTE, 1, 10_000),
            new DemandesParStatut(EN_COURS, 1, 20_000),
            new DemandesParStatut(TERMINEE, 2, 40_000),
            new DemandesParStatut(ANNULEE, 1, 80_000));

        assertThat(stats.montantDevisAcceptesXof()).isEqualTo(70_000);
    }

    @Test
    @DisplayName("la fenêtre du calcul est conservée telle quelle")
    void fenetreConservee() {
        assertThat(calculer(ligne(OUVERTE, 1)).fenetre()).isSameAs(FENETRE);
    }

    @Test
    @DisplayName("un statut présent deux fois dans le relevé est refusé (relevé incohérent)")
    void statutEnDouble() {
        assertThatThrownBy(() -> calculer(ligne(TERMINEE, 1), ligne(TERMINEE, 2)))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("TERMINEE");
    }

    @Test
    @DisplayName("relevé ou fenêtre absents : refusés")
    void absents() {
        assertThatThrownBy(() -> StatistiquesPrestataire.calculer(FENETRE, null)).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> StatistiquesPrestataire.calculer(null, List.of())).isInstanceOf(NullPointerException.class);
    }

    @Test
    @DisplayName("compteurs et montant négatifs : refusés")
    void negatifs() {
        assertThatThrownBy(() -> new StatistiquesPrestataire(FENETRE, -1, 0, 0, 0, 0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new StatistiquesPrestataire(FENETRE, 0, -1, 0, 0, 0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new StatistiquesPrestataire(FENETRE, 0, 0, -1, 0, 0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new StatistiquesPrestataire(FENETRE, 0, 0, 0, -1, 0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new StatistiquesPrestataire(FENETRE, 0, 0, 0, 0, -1)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new StatistiquesPrestataire(null, 0, 0, 0, 0, 0)).isInstanceOf(NullPointerException.class);
    }

    @Test
    @DisplayName("débordement d'un total : refusé plutôt que rendu faux")
    void debordement() {
        assertThatThrownBy(() -> calculer(ligne(EN_COURS, Long.MAX_VALUE), ligne(TERMINEE, 1)).demandesAcceptees())
            .isInstanceOf(ArithmeticException.class);
        assertThatThrownBy(() -> calculer(ligne(OUVERTE, Long.MAX_VALUE), ligne(ANNULEE, 1)).totalDemandes())
            .isInstanceOf(ArithmeticException.class);
        assertThatThrownBy(() -> calculer(
                new DemandesParStatut(OUVERTE, 1, Long.MAX_VALUE), new DemandesParStatut(TERMINEE, 1, 1)))
            .isInstanceOf(ArithmeticException.class);
    }

    @Test
    @DisplayName("des compteurs dont le total déborde sont refusés dès la construction, pas seulement à la lecture")
    void debordementALaConstruction() {
        assertThatThrownBy(() -> new StatistiquesPrestataire(FENETRE, Long.MAX_VALUE, 1, 0, 0, 0))
            .isInstanceOf(ArithmeticException.class);
        assertThatCode(() -> new StatistiquesPrestataire(FENETRE, 0, 0, 0, Long.MAX_VALUE, 0)).doesNotThrowAnyException();
    }

    /**
     * Les définitions reposent sur la machine d'états de la demande (#21). Si elle change, ce test échoue : les
     * définitions des statistiques (et l'ADR 0008) doivent être revues avec elle.
     */
    @Test
    @DisplayName("garde-fou : seul le prestataire fait passer une demande en cours ; une annulation n'a lieu qu'avant acceptation")
    void machineDEtatsSurLaquelleReposentLesDefinitions() {
        // Toute demande en cours ou terminée a été acceptée par son prestataire : la seule entrée dans EN_COURS est OUVERTE,
        // par le prestataire, et la seule entrée dans TERMINEE est EN_COURS.
        assertThat(OUVERTE.suivantsPossibles()).containsExactlyInAnyOrder(EN_COURS, ANNULEE);
        assertThat(OUVERTE.autorisesVers(EN_COURS)).containsExactly(ParticipantDemande.PRESTATAIRE);
        assertThat(EN_COURS.suivantsPossibles()).containsExactly(TERMINEE);
        // Une demande annulée ne l'a été qu'en attente (refus du prestataire ou retrait du client) ; aucune issue n'est
        // réversible.
        assertThat(OUVERTE.autorisesVers(ANNULEE))
            .isEqualTo(Set.of(ParticipantDemande.CLIENT, ParticipantDemande.PRESTATAIRE));
        assertThat(TERMINEE.suivantsPossibles()).isEmpty();
        assertThat(ANNULEE.suivantsPossibles()).isEmpty();
        assertThat(StatutDemande.values()).containsExactly(OUVERTE, EN_COURS, TERMINEE, ANNULEE);
    }

    private static StatistiquesPrestataire calculer(DemandesParStatut... lignes) {
        return StatistiquesPrestataire.calculer(FENETRE, List.of(lignes));
    }

    private static DemandesParStatut ligne(StatutDemande statut, long demandes) {
        return new DemandesParStatut(statut, demandes, 0);
    }
}
