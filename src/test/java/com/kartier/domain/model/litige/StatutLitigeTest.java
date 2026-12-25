package com.kartier.domain.model.litige;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

import java.time.Duration;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Machine d'états d'un litige (#9). Le tableau couvre les 25 couples (départ, cible) et, pour chacun, les trois
 * acteurs : aucune transition n'est implicite. Chaque cellule donne le délai minimal, compté depuis l'entrée dans le
 * statut de départ, après lequel l'acteur peut faire la transition ; une cellule absente signifie « jamais ».
 */
class StatutLitigeTest {

    @ParameterizedTest(name = "{0} → {1} : {2}")
    @CsvSource(nullValues = "AUCUN", value = {
        "OPEN,        OPEN,        AUCUN",
        "OPEN,        MEDIATION,   AUTEUR=PT48H DEFENDEUR=PT0S",
        "OPEN,        ARBITRATION, AUCUN",
        "OPEN,        RESOLVED,    AUCUN",
        "OPEN,        CLOSED,      AUTEUR=PT0S",
        "MEDIATION,   OPEN,        AUCUN",
        "MEDIATION,   MEDIATION,   AUCUN",
        "MEDIATION,   ARBITRATION, AUTEUR=PT72H DEFENDEUR=PT72H",
        "MEDIATION,   RESOLVED,    ADMINISTRATEUR=PT0S",
        "MEDIATION,   CLOSED,      AUCUN",
        "ARBITRATION, OPEN,        AUCUN",
        "ARBITRATION, MEDIATION,   AUCUN",
        "ARBITRATION, ARBITRATION, AUCUN",
        "ARBITRATION, RESOLVED,    ADMINISTRATEUR=PT0S",
        "ARBITRATION, CLOSED,      AUCUN",
        "RESOLVED,    OPEN,        AUCUN",
        "RESOLVED,    MEDIATION,   AUCUN",
        "RESOLVED,    ARBITRATION, AUCUN",
        "RESOLVED,    RESOLVED,    AUCUN",
        "RESOLVED,    CLOSED,      AUCUN",
        "CLOSED,      OPEN,        AUCUN",
        "CLOSED,      MEDIATION,   AUCUN",
        "CLOSED,      ARBITRATION, AUCUN",
        "CLOSED,      RESOLVED,    AUCUN",
        "CLOSED,      CLOSED,      AUCUN",
    })
    @DisplayName("chaque transition existe ou non, pour chaque acteur, avec son délai minimal")
    void tableDesTransitions(StatutLitige depart, StatutLitige cible, String regles) {
        Map<ActeurLitige, Duration> attendus = new EnumMap<>(ActeurLitige.class);
        if (regles != null) {
            for (String regle : regles.split(" ")) {
                String[] acteurEtDelai = regle.split("=");
                attendus.put(ActeurLitige.valueOf(acteurEtDelai[0]), Duration.parse(acteurEtDelai[1]));
            }
        }

        for (ActeurLitige acteur : ActeurLitige.values()) {
            assertThat(depart.delaiAvant(cible, acteur))
                .as("%s → %s par %s", depart, cible, acteur)
                .isEqualTo(Optional.ofNullable(attendus.get(acteur)));
        }
        assertThat(depart.suivantsPossibles().contains(cible)).isEqualTo(!attendus.isEmpty());
    }

    @Test
    @DisplayName("les délais nommés valent 48 h (réponse avant que l'auteur saisisse le médiateur) et 72 h (médiation)")
    void delaisNommes() {
        assertThat(StatutLitige.DELAI_AVANT_MEDIATION_PAR_L_AUTEUR).isEqualTo(Duration.ofHours(48));
        assertThat(StatutLitige.DUREE_MINIMALE_DE_MEDIATION).isEqualTo(Duration.ofHours(72));
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(StatutLitige.class)
    @DisplayName("aucune transition sans cible ni acteur")
    void sansCibleNiActeur(StatutLitige depart) {
        assertThat(depart.delaiAvant(null, ActeurLitige.AUTEUR)).isEmpty();
        for (StatutLitige cible : StatutLitige.values()) {
            assertThat(depart.delaiAvant(cible, null)).isEmpty();
        }
    }

    @ParameterizedTest(name = "{0} : étape suivante {1}")
    @CsvSource(nullValues = "AUCUNE", value = {
        "OPEN,        MEDIATION",
        "MEDIATION,   ARBITRATION",
        "ARBITRATION, AUCUNE",
        "RESOLVED,    AUCUNE",
        "CLOSED,      AUCUNE",
    })
    @DisplayName("l'escalade mène au palier suivant : signalement → médiation → arbitrage, puis plus rien")
    void etapeSuivante(StatutLitige depart, StatutLitige attendue) {
        assertThat(depart.etapeSuivante()).isEqualTo(Optional.ofNullable(attendue));
    }

    @ParameterizedTest(name = "{0} : en cours {1}, occupe la demande {2}")
    @CsvSource({
        "OPEN,        true,  true",
        "MEDIATION,   true,  true",
        "ARBITRATION, true,  true",
        "RESOLVED,    false, true",
        "CLOSED,      false, false",
    })
    @DisplayName("en cours tant qu'il n'est ni tranché ni retiré ; seul un litige retiré libère la demande")
    void enCoursEtOccupation(StatutLitige statut, boolean enCours, boolean occupe) {
        assertThat(statut.estEnCours()).isEqualTo(enCours);
        assertThat(statut.occupeLaDemande()).isEqualTo(occupe);
    }

    @Test
    @DisplayName("un statut définitif n'a aucune transition, un statut en cours en a au moins une")
    void definitifsSansTransition() {
        Arrays.stream(StatutLitige.values()).forEach(statut ->
            assertThat(statut.suivantsPossibles().isEmpty()).as(statut.name()).isEqualTo(!statut.estEnCours()));
    }
}
