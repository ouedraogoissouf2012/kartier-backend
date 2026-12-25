package com.kartier.domain.model.litige;

import com.kartier.domain.model.CategorieService;
import com.kartier.domain.model.Demande;
import com.kartier.domain.model.ParticipantDemande;
import com.kartier.domain.model.StatutDemande;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Point d'appui de l'escrow (#5) : ce que les litiges d'une demande imposent à ses fonds séquestrés. Les fonds sont
 * bloqués tant qu'un litige est en cours (OPEN, MEDIATION et aussi ARBITRATION) ; un litige tranché impose sa
 * répartition ; un litige retiré ne pèse plus rien.
 */
class SituationLitigieuseTest {

    private static final UUID CLIENT = UUID.fromString("cccccccc-0000-0000-0000-000000000001");
    private static final UUID PRESTATAIRE = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000002");
    private static final UUID ADMIN = UUID.fromString("adadadad-0000-0000-0000-000000000004");
    private static final UUID DEMANDE = UUID.fromString("dddddddd-0000-0000-0000-000000000005");
    private static final LocalDateTime T = LocalDateTime.of(2026, 12, 20, 9, 30);
    private static final DecisionLitige DECISION = new DecisionLitige(BeneficiaireDecision.PARTAGE, 40,
        "Accord des parties constaté par le médiateur le 21/12.", ADMIN, T.plusDays(1));

    @Test
    @DisplayName("aucun litige : fonds libres, ni litige ni décision")
    void aucunLitige() {
        SituationLitigieuse situation = SituationLitigieuse.de(terminee(), List.of());

        assertThat(situation.etat()).isEqualTo(EtatFondsLitige.LIBRE);
        assertThat(situation.fondsBloques()).isFalse();
        assertThat(situation.litige()).isEmpty();
        assertThat(situation.decision()).isEmpty();
        assertThat(situation.demandeId()).isEqualTo(DEMANDE);
    }

    @ParameterizedTest(name = "litige {0} : fonds bloqués")
    @EnumSource(value = StatutLitige.class, names = {"OPEN", "MEDIATION", "ARBITRATION"})
    @DisplayName("un litige en cours bloque les fonds, arbitrage compris : libérer pendant l'arbitrage rendrait la décision inexécutable")
    void litigeEnCours(StatutLitige statut) {
        Litige enCours = litige(statut, CLIENT);

        SituationLitigieuse situation = SituationLitigieuse.de(terminee(), List.of(litige(StatutLitige.CLOSED, PRESTATAIRE), enCours));

        assertThat(situation.etat()).isEqualTo(EtatFondsLitige.BLOQUE);
        assertThat(situation.fondsBloques()).isTrue();
        assertThat(situation.litige()).contains(enCours);
        assertThat(situation.decision()).isEmpty();
    }

    @Test
    @DisplayName("litige tranché : les fonds ne sont plus bloqués, mais leur sort suit la décision")
    void litigeTranche() {
        Litige tranche = litige(StatutLitige.RESOLVED, CLIENT);

        SituationLitigieuse situation = SituationLitigieuse.de(terminee(), List.of(tranche));

        assertThat(situation.etat()).isEqualTo(EtatFondsLitige.DECISION_A_APPLIQUER);
        assertThat(situation.fondsBloques()).isFalse();
        assertThat(situation.litige()).contains(tranche);
        assertThat(situation.decision()).contains(DECISION);
    }

    @Test
    @DisplayName("seulement des litiges retirés : fonds libres")
    void seulementRetires() {
        SituationLitigieuse situation = SituationLitigieuse.de(terminee(),
            List.of(litige(StatutLitige.CLOSED, CLIENT), litige(StatutLitige.CLOSED, PRESTATAIRE)));

        assertThat(situation.etat()).isEqualTo(EtatFondsLitige.LIBRE);
        assertThat(situation.fondsBloques()).isFalse();
        assertThat(situation.litige()).isEmpty();
    }

    @Test
    @DisplayName("fin du délai de signalement : clôture de la demande terminée + 7 jours ; aucune pour une demande en cours")
    void finDuDelaiDeSignalement() {
        assertThat(SituationLitigieuse.de(terminee(), List.of()).finDuDelaiDeSignalement()).contains(T.plusDays(7));
        assertThat(SituationLitigieuse.de(terminee().toBuilder().statut(StatutDemande.EN_COURS).build(), List.of())
            .finDuDelaiDeSignalement()).isEmpty();
    }

    @Test
    @DisplayName("des litiges d'une autre demande, ou deux litiges non retirés (interdit par la base), sont une erreur")
    void incoherences() {
        Litige ailleurs = litige(StatutLitige.OPEN, CLIENT).toBuilder().demandeId(UUID.randomUUID()).build();

        assertThatThrownBy(() -> SituationLitigieuse.de(terminee(), List.of(ailleurs)))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> SituationLitigieuse.de(terminee(),
            List.of(litige(StatutLitige.RESOLVED, CLIENT), litige(StatutLitige.OPEN, PRESTATAIRE))))
            .isInstanceOf(IllegalStateException.class);
    }

    private static Demande terminee() {
        return Demande.builder()
            .id(DEMANDE)
            .clientId(CLIENT)
            .prestataireId(PRESTATAIRE)
            .categorie(CategorieService.ELECTRICITE)
            .titre("Prise grillée")
            .statut(StatutDemande.TERMINEE)
            .createdAt(T.minusDays(3))
            .updatedAt(T)
            .build();
    }

    private static Litige litige(StatutLitige statut, UUID auteur) {
        Litige.Builder base = Litige.builder()
            .id(UUID.randomUUID())
            .demandeId(DEMANDE)
            .auteurId(auteur)
            .roleAuteur(auteur.equals(CLIENT) ? ParticipantDemande.CLIENT : ParticipantDemande.PRESTATAIRE)
            .motif(MotifLitige.AUTRE)
            .description("Description suffisamment longue du problème.")
            .statut(statut)
            .ouvertLe(T.plusHours(1));
        return switch (statut) {
            case OPEN -> base.build();
            case MEDIATION -> base.mediationLe(T.plusHours(2)).mediationDemandeePar(ActeurLitige.DEFENDEUR).build();
            case ARBITRATION -> base.mediationLe(T.plusHours(2)).mediationDemandeePar(ActeurLitige.DEFENDEUR)
                .arbitrageLe(T.plusDays(4)).arbitrageDemandePar(ActeurLitige.AUTEUR).build();
            case RESOLVED -> base.mediationLe(T.plusHours(2)).mediationDemandeePar(ActeurLitige.DEFENDEUR)
                .closLe(T.plusDays(1)).decision(DECISION).build();
            case CLOSED -> base.closLe(T.plusHours(3)).build();
        };
    }
}
