package com.kartier.domain.model.litige;

import com.kartier.domain.exception.LitigeInvalideException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.LocalDateTime;
import java.util.UUID;

import static com.kartier.domain.model.litige.BeneficiaireDecision.CLIENT;
import static com.kartier.domain.model.litige.BeneficiaireDecision.PARTAGE;
import static com.kartier.domain.model.litige.BeneficiaireDecision.PRESTATAIRE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Décision d'un administrateur sur un litige (#9) : en faveur de qui, quelle part revient au prestataire, et
 * pourquoi. C'est la donnée d'entrée de l'escrow (#5) et du Trust Score : elle doit être complète et sans ambiguïté.
 */
class DecisionLitigeTest {

    private static final UUID ADMIN = UUID.fromString("adadadad-0000-0000-0000-000000000001");
    private static final LocalDateTime MAINTENANT = LocalDateTime.of(2026, 12, 25, 10, 30, 15, 123_456_789);
    private static final String MOTIVATION = "Photos du chantier : le joint fuit toujours après l'intervention.";

    @Nested
    @DisplayName("prononcer")
    class Prononcer {

        @ParameterizedTest(name = "{0} {1} : part du prestataire {2} %")
        @CsvSource(nullValues = "SANS", value = {
            "CLIENT,      SANS, 0",
            "PRESTATAIRE, SANS, 100",
            "PARTAGE,     1,    1",
            "PARTAGE,     30,   30",
            "PARTAGE,     99,   99",
        })
        @DisplayName("la part du prestataire découle du bénéficiaire, et n'est saisie que pour un partage")
        void partDuPrestataire(BeneficiaireDecision enFaveurDe, Integer saisie, int attendue) {
            DecisionLitige decision = DecisionLitige.prononcer(enFaveurDe, saisie, MOTIVATION, ADMIN, MAINTENANT);

            assertThat(decision.enFaveurDe()).isEqualTo(enFaveurDe);
            assertThat(decision.partPrestatairePourcent()).isEqualTo(attendue);
            assertThat(decision.motivation()).isEqualTo(MOTIVATION);
            assertThat(decision.decideePar()).isEqualTo(ADMIN);
            assertThat(decision.decideeLe()).isEqualTo(MAINTENANT.withNano(123_456_000));
        }

        @ParameterizedTest(name = "partage à {0} %")
        @ValueSource(ints = {-1, 0, 100, 101})
        @DisplayName("un partage donne à chacun une part non nulle : de 1 à 99 % pour le prestataire")
        void partageHorsBornes(int part) {
            assertThatThrownBy(() -> DecisionLitige.prononcer(PARTAGE, part, MOTIVATION, ADMIN, MAINTENANT))
                .isInstanceOf(LitigeInvalideException.class)
                .hasMessageContaining("entre 1 et 99");
        }

        @Test
        @DisplayName("un partage sans part est refusé")
        void partageSansPart() {
            assertThatThrownBy(() -> DecisionLitige.prononcer(PARTAGE, null, MOTIVATION, ADMIN, MAINTENANT))
                .isInstanceOf(LitigeInvalideException.class)
                .hasMessageContaining("part du prestataire est obligatoire");
        }

        @ParameterizedTest(name = "{0} avec une part de {1} %")
        @CsvSource({"CLIENT, 0", "CLIENT, 40", "PRESTATAIRE, 100", "PRESTATAIRE, 60"})
        @DisplayName("une part accompagnant une décision entière est ambiguë : refusée, même cohérente")
        void partHorsPartage(BeneficiaireDecision enFaveurDe, int part) {
            assertThatThrownBy(() -> DecisionLitige.prononcer(enFaveurDe, part, MOTIVATION, ADMIN, MAINTENANT))
                .isInstanceOf(LitigeInvalideException.class)
                .hasMessageContaining("partage");
        }

        @Test
        @DisplayName("le bénéficiaire est obligatoire")
        void sansBeneficiaire() {
            assertThatThrownBy(() -> DecisionLitige.prononcer(null, null, MOTIVATION, ADMIN, MAINTENANT))
                .isInstanceOf(LitigeInvalideException.class);
        }

        @Test
        @DisplayName("motivation : espaces de bord retirés ; de 20 à 2000 caractères ; sauts de ligne admis")
        void motivationBornee() {
            String vingt = "a".repeat(DecisionLitige.MOTIVATION_LONGUEUR_MIN);
            String deuxMille = "b".repeat(DecisionLitige.MOTIVATION_LONGUEUR_MAX);

            assertThat(DecisionLitige.prononcer(CLIENT, null, "  " + vingt + "\n ", ADMIN, MAINTENANT).motivation())
                .isEqualTo(vingt);
            assertThat(DecisionLitige.prononcer(CLIENT, null, deuxMille, ADMIN, MAINTENANT).motivation())
                .isEqualTo(deuxMille);
            assertThat(DecisionLitige.prononcer(CLIENT, null, "Ligne un\nligne deux\tfin.", ADMIN, MAINTENANT).motivation())
                .isEqualTo("Ligne un\nligne deux\tfin.");
            assertThat(DecisionLitige.MOTIVATION_LONGUEUR_MIN).isEqualTo(20);
            assertThat(DecisionLitige.MOTIVATION_LONGUEUR_MAX).isEqualTo(2000);
        }

        @ParameterizedTest(name = "motivation « {0} »")
        @ValueSource(strings = {"", "   ", "Trop court, refusé"})
        @DisplayName("une décision sans motivation réelle est refusée")
        void motivationAbsenteOuTropCourte(String motivation) {
            assertThatThrownBy(() -> DecisionLitige.prononcer(CLIENT, null, motivation, ADMIN, MAINTENANT))
                .isInstanceOf(LitigeInvalideException.class)
                .hasMessageContaining("motivation");
        }

        @Test
        @DisplayName("motivation absente, trop longue ou avec un caractère de contrôle : refusée")
        void motivationInvalide() {
            assertThatThrownBy(() -> DecisionLitige.prononcer(CLIENT, null, null, ADMIN, MAINTENANT))
                .isInstanceOf(LitigeInvalideException.class);
            assertThatThrownBy(() -> DecisionLitige.prononcer(CLIENT, null, "c".repeat(2001), ADMIN, MAINTENANT))
                .isInstanceOf(LitigeInvalideException.class)
                .hasMessageContaining("2000");
            assertThatThrownBy(() -> DecisionLitige.prononcer(CLIENT, null, MOTIVATION + "\u0000", ADMIN, MAINTENANT))
                .isInstanceOf(LitigeInvalideException.class)
                .hasMessageContaining("contrôle");
        }
    }

    @Nested
    @DisplayName("repartir un montant séquestré (#5)")
    class Repartir {

        @ParameterizedTest(name = "{0} FCFA, {1} % au prestataire : {2} / {3}")
        @CsvSource({
            "10000, 30, 3000, 7000",
            "10001, 33, 3300, 6701",
            "99,    50, 49,   50",
            "1,     99, 0,    1",
            "0,     50, 0,    0",
        })
        @DisplayName("part du prestataire arrondie au franc inférieur, le reste au client : la somme est exacte")
        void partage(long montant, int part, long prestataire, long client) {
            Repartition repartition = partage(part).repartir(montant);

            assertThat(repartition.partPrestataireXof()).isEqualTo(prestataire);
            assertThat(repartition.partClientXof()).isEqualTo(client);
            assertThat(repartition.partPrestataireXof() + repartition.partClientXof()).isEqualTo(montant);
        }

        @Test
        @DisplayName("décision entière : tout au bénéficiaire")
        void decisionEntiere() {
            assertThat(DecisionLitige.prononcer(CLIENT, null, MOTIVATION, ADMIN, MAINTENANT).repartir(25_000))
                .isEqualTo(new Repartition(0, 25_000));
            assertThat(DecisionLitige.prononcer(PRESTATAIRE, null, MOTIVATION, ADMIN, MAINTENANT).repartir(25_000))
                .isEqualTo(new Repartition(25_000, 0));
        }

        @Test
        @DisplayName("aucun débordement, même sur le plus grand montant représentable")
        void sansDebordement() {
            Repartition repartition = partage(50).repartir(Long.MAX_VALUE);

            assertThat(repartition.partPrestataireXof()).isEqualTo(Long.MAX_VALUE / 2);
            assertThat(repartition.partClientXof()).isEqualTo(Long.MAX_VALUE - Long.MAX_VALUE / 2);
        }

        @Test
        @DisplayName("un montant négatif n'a pas de sens")
        void montantNegatif() {
            assertThatThrownBy(() -> partage(50).repartir(-1)).isInstanceOf(IllegalArgumentException.class);
        }

        private DecisionLitige partage(int part) {
            return DecisionLitige.prononcer(PARTAGE, part, MOTIVATION, ADMIN, MAINTENANT);
        }
    }

    @Nested
    @DisplayName("invariants (reconstitution depuis la base)")
    class Invariants {

        @ParameterizedTest(name = "{0} à {1} %")
        @CsvSource({"CLIENT, 1", "PRESTATAIRE, 99", "PARTAGE, 0", "PARTAGE, 100"})
        @DisplayName("la part doit correspondre au bénéficiaire")
        void partIncoherente(BeneficiaireDecision enFaveurDe, int part) {
            assertThatThrownBy(() -> new DecisionLitige(enFaveurDe, part, MOTIVATION, ADMIN, MAINTENANT))
                .isInstanceOf(IllegalArgumentException.class);
        }

        @Test
        @DisplayName("tous les champs sont obligatoires")
        void champsObligatoires() {
            assertThatThrownBy(() -> new DecisionLitige(null, 0, MOTIVATION, ADMIN, MAINTENANT))
                .isInstanceOf(NullPointerException.class);
            assertThatThrownBy(() -> new DecisionLitige(CLIENT, 0, null, ADMIN, MAINTENANT))
                .isInstanceOf(NullPointerException.class);
            assertThatThrownBy(() -> new DecisionLitige(CLIENT, 0, MOTIVATION, null, MAINTENANT))
                .isInstanceOf(NullPointerException.class);
            assertThatThrownBy(() -> new DecisionLitige(CLIENT, 0, MOTIVATION, ADMIN, null))
                .isInstanceOf(NullPointerException.class);
        }
    }
}
