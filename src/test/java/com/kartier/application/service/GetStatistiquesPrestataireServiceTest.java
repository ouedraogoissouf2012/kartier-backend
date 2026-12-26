package com.kartier.application.service;

import com.kartier.application.fake.HorlogeDeTest;
import com.kartier.application.fake.InMemoryDemandesRecuesParStatut;
import com.kartier.application.fake.InMemoryDemandesRecuesParStatut.Appel;
import com.kartier.application.port.in.GetStatistiquesPrestataireUseCase.Query;
import com.kartier.domain.model.statistiques.DemandesParStatut;
import com.kartier.domain.model.statistiques.FenetreStatistiques;
import com.kartier.domain.model.statistiques.PeriodeStatistiques;
import com.kartier.domain.model.statistiques.StatistiquesPrestataire;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import static com.kartier.domain.model.StatutDemande.ANNULEE;
import static com.kartier.domain.model.StatutDemande.EN_COURS;
import static com.kartier.domain.model.StatutDemande.OUVERTE;
import static com.kartier.domain.model.StatutDemande.TERMINEE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Statistiques du prestataire connecté (#27) : le relevé de ses demandes reçues dans la fenêtre qui finit à l'instant de
 * l'horloge injectée, puis le calcul du domaine. Aucune relecture du compte : il ne lit que ses propres demandes (ADR 0007,
 * règle 4 ; ADR 0008).
 */
class GetStatistiquesPrestataireServiceTest {

    /** Instant de l'horloge, avec des nanosecondes : la fin de la fenêtre est tronquée à la microseconde (TIMESTAMP). */
    private static final LocalDateTime T0 = LocalDateTime.of(2026, 12, 26, 10, 0, 0, 123_456_789);
    private static final LocalDateTime FIN = LocalDateTime.of(2026, 12, 26, 10, 0, 0, 123_456_000);
    private static final UUID PRESTATAIRE = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000027");

    private InMemoryDemandesRecuesParStatut demandes;
    private HorlogeDeTest horloge;
    private GetStatistiquesPrestataireService service;

    @BeforeEach
    void setUp() {
        demandes = new InMemoryDemandesRecuesParStatut();
        horloge = new HorlogeDeTest(T0);
        service = new GetStatistiquesPrestataireService(demandes, horloge);
    }

    @Test
    @DisplayName("30j : relevé du prestataire sur [fin − 30 jours, fin], fin = horloge tronquée à la microseconde ; calcul du domaine")
    void trenteJours() {
        List<DemandesParStatut> releve = List.of(
            new DemandesParStatut(OUVERTE, 2, 0),
            new DemandesParStatut(EN_COURS, 3, 60_000),
            new DemandesParStatut(TERMINEE, 11, 250_000),
            new DemandesParStatut(ANNULEE, 1, 15_000));
        demandes.releve(releve);

        StatistiquesPrestataire stats = service.execute(new Query(PRESTATAIRE, PeriodeStatistiques.TRENTE_JOURS));

        FenetreStatistiques attendue = new FenetreStatistiques(PeriodeStatistiques.TRENTE_JOURS, FIN.minusDays(30), FIN);
        assertThat(demandes.appels()).containsExactly(new Appel(PRESTATAIRE, attendue));
        assertThat(stats).isEqualTo(StatistiquesPrestataire.calculer(attendue, releve));
        assertThat(stats.totalDemandes()).isEqualTo(17);
        assertThat(stats.tauxAcceptation()).hasValue(93);
        assertThat(stats.montantDevisAcceptesXof()).isEqualTo(310_000);
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(PeriodeStatistiques.class)
    @DisplayName("chaque période : la fenêtre qui finit à l'instant de l'horloge")
    void chaquePeriode(PeriodeStatistiques periode) {
        StatistiquesPrestataire stats = service.execute(new Query(PRESTATAIRE, periode));

        FenetreStatistiques attendue = FenetreStatistiques.finissantA(periode, FIN);
        assertThat(demandes.appels()).containsExactly(new Appel(PRESTATAIRE, attendue));
        assertThat(stats.fenetre()).isEqualTo(attendue);
    }

    @Test
    @DisplayName("tout : aucune borne basse, la fin reste l'instant de l'horloge")
    void tout() {
        StatistiquesPrestataire stats = service.execute(new Query(PRESTATAIRE, PeriodeStatistiques.TOUT));

        assertThat(demandes.appels()).extracting(Appel::fenetre)
            .containsExactly(new FenetreStatistiques(PeriodeStatistiques.TOUT, null, FIN));
        assertThat(stats.fenetre().debut()).isNull();
    }

    @Test
    @DisplayName("aucune demande : statistiques à zéro, taux absent")
    void aucuneDemande() {
        StatistiquesPrestataire stats = service.execute(new Query(PRESTATAIRE, PeriodeStatistiques.SEPT_JOURS));

        assertThat(stats.totalDemandes()).isZero();
        assertThat(stats.tauxAcceptation()).isEmpty();
    }

    @Test
    @DisplayName("l'heure est relue à chaque appel : la fenêtre suit l'horloge")
    void horlogeRelueAChaqueAppel() {
        service.execute(new Query(PRESTATAIRE, PeriodeStatistiques.SEPT_JOURS));
        horloge.regler(T0.plusDays(3));
        service.execute(new Query(PRESTATAIRE, PeriodeStatistiques.SEPT_JOURS));

        assertThat(demandes.appels()).extracting(appel -> appel.fenetre().fin())
            .containsExactly(FIN, FIN.plusDays(3));
    }

    @Test
    @DisplayName("fin à l'heure locale du fuseau de l'horloge, comme les dates écrites par Hibernate")
    void fuseauDeLHorloge() {
        Clock paris = Clock.fixed(LocalDateTime.of(2026, 7, 1, 8, 0).toInstant(ZoneOffset.UTC), ZoneId.of("Europe/Paris"));
        new GetStatistiquesPrestataireService(demandes, paris)
            .execute(new Query(PRESTATAIRE, PeriodeStatistiques.TOUT));

        assertThat(demandes.appels()).extracting(appel -> appel.fenetre().fin())
            .containsExactly(LocalDateTime.of(2026, 7, 1, 10, 0));
    }

    @Test
    @DisplayName("prestataire ou période absents : requête refusée")
    void requeteIncomplete() {
        assertThatThrownBy(() -> new Query(null, PeriodeStatistiques.TOUT)).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new Query(PRESTATAIRE, null)).isInstanceOf(NullPointerException.class);
    }
}
