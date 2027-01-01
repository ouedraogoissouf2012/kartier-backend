package com.kartier.domain.model;

import com.kartier.domain.exception.AccesDemandeRefuseException;
import com.kartier.domain.exception.CodeRefus;
import com.kartier.domain.exception.CoordonneesInvalidesException;
import com.kartier.domain.exception.TransitionStatutInvalideException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DemandeTest {

    private static final UUID CLIENT = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000001");
    private static final UUID PRESTATAIRE = UUID.fromString("bbbbbbbb-0000-0000-0000-000000000002");
    private static final UUID INTRUS = UUID.fromString("cccccccc-0000-0000-0000-000000000003");

    @Nested
    @DisplayName("participant(userId)")
    class Participant {

        @Test
        @DisplayName("le client et le prestataire de la demande sont reconnus, personne d'autre")
        void reconnaitLesParticipants() {
            Demande demande = demande(StatutDemande.OUVERTE);

            assertThat(demande.participant(CLIENT)).contains(ParticipantDemande.CLIENT);
            assertThat(demande.participant(PRESTATAIRE)).contains(ParticipantDemande.PRESTATAIRE);
            assertThat(demande.participant(INTRUS)).isEmpty();
            assertThat(demande.participant(null)).isEmpty();
        }

        @Test
        @DisplayName("demande sans prestataire : aucun prestataire ne peut s'en réclamer")
        void sansPrestataire() {
            Demande demande = demande(StatutDemande.OUVERTE).toBuilder().prestataireId(null).build();

            assertThat(demande.participant(PRESTATAIRE)).isEmpty();
            assertThat(demande.participant(CLIENT)).contains(ParticipantDemande.CLIENT);
        }

        @Test
        @DisplayName("si la même personne est client et prestataire, elle n'a que les droits du client")
        void moindrePrivilege() {
            Demande demande = demande(StatutDemande.OUVERTE).toBuilder().prestataireId(CLIENT).build();

            assertThat(demande.participant(CLIENT)).contains(ParticipantDemande.CLIENT);
        }
    }

    @Nested
    @DisplayName("changerStatut(userId, cible)")
    class ChangerStatut {

        @ParameterizedTest(name = "{1} fait passer {0} à {2}")
        @CsvSource({
            "OUVERTE,  PRESTATAIRE, EN_COURS",
            "OUVERTE,  PRESTATAIRE, ANNULEE",
            "OUVERTE,  CLIENT,      ANNULEE",
            "EN_COURS, PRESTATAIRE, TERMINEE",
        })
        @DisplayName("transitions permises : nouvelle demande au statut cible, l'originale est inchangée")
        void transitionsPermises(StatutDemande depart, ParticipantDemande acteur, StatutDemande cible) {
            Demande originale = demande(depart);

            Demande modifiee = originale.changerStatut(idDe(acteur), cible);

            assertThat(modifiee).isNotSameAs(originale);
            assertThat(modifiee.getStatut()).isEqualTo(cible);
            assertThat(originale.getStatut()).isEqualTo(depart);
            assertThat(modifiee).usingRecursiveComparison().ignoringFields("statut").isEqualTo(originale);
        }

        @ParameterizedTest(name = "un tiers tente {0} → {1}")
        @CsvSource({"OUVERTE, EN_COURS", "OUVERTE, ANNULEE", "EN_COURS, TERMINEE", "TERMINEE, OUVERTE"})
        @DisplayName("un utilisateur étranger à la demande est refusé, même pour une transition inexistante")
        void tiersRefuse(StatutDemande depart, StatutDemande cible) {
            // Même refus qu'une demande inexistante (UpdateDemandeStatutService, #28) : rien n'apprend au tiers qu'elle existe.
            assertThatThrownBy(() -> demande(depart).changerStatut(INTRUS, cible))
                .isInstanceOf(AccesDemandeRefuseException.class)
                .hasMessage("Demande inaccessible")
                .extracting(erreur -> ((AccesDemandeRefuseException) erreur).getCode()).isEqualTo(CodeRefus.ACCES_REFUSE);
        }

        @ParameterizedTest(name = "le client tente {0} → {1}")
        @CsvSource({"OUVERTE, EN_COURS, Le client de la demande ne peut pas l'accepter",
            "EN_COURS, TERMINEE, Le client de la demande ne peut pas la terminer"})
        @DisplayName("le client ne peut ni accepter sa propre demande ni la déclarer terminée : message sans nom de statut (#28)")
        void clientNePeutPasAccepterNiTerminer(StatutDemande depart, StatutDemande cible, String message) {
            assertThatThrownBy(() -> demande(depart).changerStatut(CLIENT, cible))
                .isInstanceOf(AccesDemandeRefuseException.class)
                .hasMessage(message)
                .extracting(erreur -> ((AccesDemandeRefuseException) erreur).getCode()).isEqualTo(CodeRefus.ACCES_REFUSE);
        }

        @ParameterizedTest(name = "{0} → {1} : « {2} »")
        @CsvSource({
            "OUVERTE,  OUVERTE,  Cette demande est déjà ouverte",
            "OUVERTE,  TERMINEE, Une demande ouverte ne peut pas être terminée",
            "EN_COURS, OUVERTE,  Une demande en cours ne peut pas être rouverte",
            "EN_COURS, EN_COURS, Cette demande est déjà en cours",
            "EN_COURS, ANNULEE,  Une demande en cours ne peut pas être annulée",
            "TERMINEE, OUVERTE,  Cette demande est terminée : son statut ne peut plus changer",
            "TERMINEE, ANNULEE,  Cette demande est terminée : son statut ne peut plus changer",
            "ANNULEE,  OUVERTE,  Cette demande est annulée : son statut ne peut plus changer",
            "ANNULEE,  EN_COURS, Cette demande est annulée : son statut ne peut plus changer",
        })
        @DisplayName("transition inexistante demandée par un participant : 409 typé, message présentable sans nom de statut (#28)")
        void transitionInexistante(StatutDemande depart, StatutDemande cible, String message) {
            assertThatThrownBy(() -> demande(depart).changerStatut(PRESTATAIRE, cible))
                .isInstanceOf(TransitionStatutInvalideException.class)
                .hasMessage(message)
                .extracting(erreur -> ((TransitionStatutInvalideException) erreur).getCode())
                .isEqualTo(CodeRefus.TRANSITION_STATUT_INVALIDE);
        }

        @Test
        @DisplayName("statut cible absent : refus explicite")
        void cibleAbsente() {
            assertThatThrownBy(() -> demande(StatutDemande.OUVERTE).changerStatut(PRESTATAIRE, null))
                .isInstanceOf(TransitionStatutInvalideException.class)
                .hasMessage("Le nouveau statut de la demande est obligatoire");
        }
    }

    @Nested
    @DisplayName("toBuilder()")
    class ToBuilder {

        @Test
        @DisplayName("recopie chacun des champs de la demande")
        void recopieTousLesChamps() throws IllegalAccessException {
            Demande originale = demande(StatutDemande.EN_COURS);

            Demande copie = originale.toBuilder().build();

            assertThat(copie).isNotSameAs(originale);
            for (Field champ : champsDInstance()) {
                assertThat(champ.get(copie)).as("champ %s", champ.getName()).isEqualTo(champ.get(originale));
            }
        }

        /** Garde : un champ laissé à sa valeur par défaut masquerait un oubli dans toBuilder(). */
        @Test
        @DisplayName("le jeu de test renseigne chaque champ de Demande avec une valeur différente du défaut")
        void leJeuDeTestRenseigneChaqueChamp() throws IllegalAccessException {
            Demande originale = demande(StatutDemande.EN_COURS);

            assertThat(champsDInstance()).isNotEmpty();
            for (Field champ : champsDInstance()) {
                assertThat(champ.get(originale))
                    .as("champ %s non renseigné dans le jeu de test", champ.getName())
                    .isNotNull()
                    .isNotEqualTo(Array.get(Array.newInstance(champ.getType(), 1), 0));
            }
        }
    }

    @Nested
    @DisplayName("position (#33)")
    class Position {

        @Test
        @DisplayName("sans coordonnées : une demande sans position")
        void sansPosition() {
            Demande demande = demande(StatutDemande.OUVERTE).toBuilder().latitude(null).longitude(null).build();

            assertThat(demande.getLatitude()).isNull();
            assertThat(demande.getLongitude()).isNull();
        }

        @ParameterizedTest(name = "({0}, {1})")
        @CsvSource({"5.35, -3.98", "90, 180", "-90, -180", "0, 0"})
        @DisplayName("les deux coordonnées d'un point de la Terre, bornes comprises : gardées telles quelles")
        void positionValide(double latitude, double longitude) {
            Demande demande = demande(StatutDemande.OUVERTE).toBuilder().latitude(latitude).longitude(longitude).build();

            assertThat(demande.getLatitude()).isEqualTo(latitude);
            assertThat(demande.getLongitude()).isEqualTo(longitude);
        }

        @Test
        @DisplayName("une coordonnée seule : aucune demande ne se construit (400 COORDONNEES_INVALIDES)")
        void coordonneeSeule() {
            assertThatThrownBy(() -> demande(StatutDemande.OUVERTE).toBuilder().longitude(null).build())
                .isInstanceOf(CoordonneesInvalidesException.class)
                .hasMessage("Coordonnées incomplètes : la latitude et la longitude vont ensemble");
            assertThatThrownBy(() -> demande(StatutDemande.OUVERTE).toBuilder().latitude(null).build())
                .isInstanceOf(CoordonneesInvalidesException.class);
        }

        @ParameterizedTest(name = "({0}, {1})")
        @CsvSource({
            "90.000001, 0", "-90.000001, 0", "1000, 0", "NaN, 0", "Infinity, 0", "-Infinity, 0",
            "0, 180.000001", "0, -180.000001", "0, NaN", "0, Infinity",
        })
        @DisplayName("hors bornes ou non finie : aucune demande ne se construit (400 COORDONNEES_INVALIDES)")
        void positionInvalide(double latitude, double longitude) {
            Demande.Builder invalide = demande(StatutDemande.OUVERTE).toBuilder().latitude(latitude).longitude(longitude);

            assertThatThrownBy(invalide::build)
                .isInstanceOf(CoordonneesInvalidesException.class)
                .satisfies(e -> assertThat(((CoordonneesInvalidesException) e).getCode()).isEqualTo(CodeRefus.COORDONNEES_INVALIDES));
        }
    }

    private static UUID idDe(ParticipantDemande acteur) {
        return acteur == ParticipantDemande.CLIENT ? CLIENT : PRESTATAIRE;
    }

    private static List<Field> champsDInstance() {
        return Arrays.stream(Demande.class.getDeclaredFields())
            .filter(champ -> !Modifier.isStatic(champ.getModifiers()))
            .filter(champ -> !champ.isSynthetic())
            .peek(champ -> champ.setAccessible(true))
            .toList();
    }

    static Demande demande(StatutDemande statut) {
        return Demande.builder()
            .id(UUID.fromString("dddddddd-0000-0000-0000-000000000004"))
            .clientId(CLIENT)
            .clientNom("Awa Koné")
            .prestataireId(PRESTATAIRE)
            .prestataireNom("Yao Kouassi")
            .categorie(CategorieService.PLOMBERIE)
            .titre("Fuite sous l'évier")
            .description("L'eau coule depuis ce matin")
            .adresse("Cocody, Abidjan")
            .latitude(5.35)
            .longitude(-3.98)
            .statut(statut)
            .createdAt(LocalDateTime.of(2026, 3, 1, 10, 0))
            .updatedAt(LocalDateTime.of(2026, 3, 2, 11, 0))
            .build();
    }
}
