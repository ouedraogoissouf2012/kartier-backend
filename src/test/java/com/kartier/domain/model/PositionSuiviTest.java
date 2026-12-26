package com.kartier.domain.model;

import com.kartier.domain.exception.AccesSuiviRefuseException;
import com.kartier.domain.exception.CodeRefus;
import com.kartier.domain.exception.ConflitSuiviException;
import com.kartier.domain.exception.CoordonneesInvalidesException;
import com.kartier.domain.exception.PublicationTropFrequenteException;
import com.kartier.domain.vo.GeoLocation;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Règles du suivi GPS (#11). Une position du prestataire est une donnée personnelle sensible :
 * <ul>
 *   <li>seul le prestataire de la demande la publie, et seulement pendant l'intervention ({@code EN_COURS}) ;</li>
 *   <li>seul le client de la demande la suit (abonnement et lecture) : ni un tiers, ni le prestataire lui-même ;</li>
 *   <li>elle expire 4 h après sa réception par le serveur, quelle que soit l'horloge du téléphone ;</li>
 *   <li>une position au plus toutes les 2 s par demande.</li>
 * </ul>
 */
class PositionSuiviTest {

    private static final UUID CLIENT = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000001");
    private static final UUID PRESTATAIRE = UUID.fromString("bbbbbbbb-0000-0000-0000-000000000002");
    private static final UUID TIERS = UUID.fromString("cccccccc-0000-0000-0000-000000000003");
    private static final UUID DEMANDE = UUID.fromString("dddddddd-0000-0000-0000-000000000004");
    private static final UUID AUTRE_DEMANDE = UUID.fromString("eeeeeeee-0000-0000-0000-000000000005");

    /** Avec des nanosecondes : la position est datée à la microseconde, précision commune à la JVM et à PostgreSQL. */
    private static final LocalDateTime MAINTENANT = LocalDateTime.of(2026, 12, 25, 9, 30, 15, 123_456_789);
    private static final LocalDateTime RECUE_LE = LocalDateTime.of(2026, 12, 25, 9, 30, 15, 123_456_000);

    @Test
    @DisplayName("une position est conservée 4 h ; une position au plus toutes les 2 s")
    void constantes() {
        assertThat(PositionSuivi.DUREE_CONSERVATION).isEqualTo(Duration.ofHours(4));
        assertThat(PositionSuivi.INTERVALLE_MINIMAL).isEqualTo(Duration.ofSeconds(2));
    }

    @Nested
    @DisplayName("publier(demande, auteur, latitude, longitude, maintenant)")
    class Publier {

        @Test
        @DisplayName("le prestataire d'une demande EN_COURS publie : position datée par le serveur, à la microseconde")
        void lePrestatairePublie() {
            PositionSuivi position = PositionSuivi.publier(demande(StatutDemande.EN_COURS), PRESTATAIRE, 5.3364, -4.0267, MAINTENANT);

            assertThat(position).isEqualTo(new PositionSuivi(DEMANDE, new GeoLocation(5.3364, -4.0267), RECUE_LE));
        }

        @Test
        @DisplayName("un tiers est refusé comme si la demande n'existait pas")
        void tiersRefuse() {
            assertThatThrownBy(() -> PositionSuivi.publier(demande(StatutDemande.EN_COURS), TIERS, 5.3, -4.0, MAINTENANT))
                .isInstanceOf(AccesSuiviRefuseException.class)
                .hasMessage("Demande inaccessible");
        }

        @Test
        @DisplayName("un utilisateur absent (null) est un tiers")
        void auteurAbsent() {
            assertThatThrownBy(() -> PositionSuivi.publier(demande(StatutDemande.EN_COURS), null, 5.3, -4.0, MAINTENANT))
                .isInstanceOf(AccesSuiviRefuseException.class)
                .hasMessage("Demande inaccessible");
        }

        @Test
        @DisplayName("le client de la demande ne publie pas de position")
        void clientRefuse() {
            assertThatThrownBy(() -> PositionSuivi.publier(demande(StatutDemande.EN_COURS), CLIENT, 5.3, -4.0, MAINTENANT))
                .isInstanceOf(AccesSuiviRefuseException.class)
                .hasMessage("Seul le prestataire de la demande publie sa position");
        }

        @Test
        @DisplayName("si la même personne est client et prestataire, elle n'a que les droits du client : pas de publication")
        void memePersonne() {
            Demande demande = demande(StatutDemande.EN_COURS).toBuilder().prestataireId(CLIENT).build();

            assertThatThrownBy(() -> PositionSuivi.publier(demande, CLIENT, 5.3, -4.0, MAINTENANT))
                .isInstanceOf(AccesSuiviRefuseException.class)
                .hasMessage("Seul le prestataire de la demande publie sa position");
        }

        @ParameterizedTest(name = "demande {0}")
        @EnumSource(value = StatutDemande.class, names = "EN_COURS", mode = EnumSource.Mode.EXCLUDE)
        @DisplayName("hors intervention (OUVERTE, TERMINEE, ANNULEE) : aucune position n'est acceptée")
        void horsIntervention(StatutDemande statut) {
            assertThatThrownBy(() -> PositionSuivi.publier(demande(statut), PRESTATAIRE, 5.3, -4.0, MAINTENANT))
                .isInstanceOf(ConflitSuiviException.class)
                .hasMessage("Le suivi n'est possible que pendant l'intervention : cette demande est " + statut.libelle())
                .extracting(erreur -> ((ConflitSuiviException) erreur).getCode()).isEqualTo(CodeRefus.SUIVI_HORS_INTERVENTION);
        }

        @Test
        @DisplayName("coordonnées hors bornes : refusées")
        void coordonneesInvalides() {
            assertThatThrownBy(() -> PositionSuivi.publier(demande(StatutDemande.EN_COURS), PRESTATAIRE, 90.5, -4.0, MAINTENANT))
                .isInstanceOf(CoordonneesInvalidesException.class);
            assertThatThrownBy(() -> PositionSuivi.publier(demande(StatutDemande.EN_COURS), PRESTATAIRE, 5.3, -180.5, MAINTENANT))
                .isInstanceOf(CoordonneesInvalidesException.class);
        }

        @Test
        @DisplayName("ordre des contrôles : l'accès d'abord (un tiers n'apprend rien de l'état de la demande ni de sa saisie)")
        void accesDAbord() {
            Demande terminee = demande(StatutDemande.TERMINEE);

            assertThatThrownBy(() -> PositionSuivi.publier(terminee, TIERS, Double.NaN, 500, MAINTENANT))
                .hasMessage("Demande inaccessible");
            assertThatThrownBy(() -> PositionSuivi.publier(terminee, CLIENT, Double.NaN, 500, MAINTENANT))
                .hasMessage("Seul le prestataire de la demande publie sa position");
            assertThatThrownBy(() -> PositionSuivi.publier(terminee, PRESTATAIRE, Double.NaN, 500, MAINTENANT))
                .isInstanceOf(ConflitSuiviException.class);
        }
    }

    @Nested
    @DisplayName("exigerIntervalleRespectePar(suivante) : une position au plus toutes les 2 s")
    class Intervalle {

        private final PositionSuivi precedente = position(DEMANDE, RECUE_LE);

        @Test
        @DisplayName("au même instant, ou moins de 2 s après : refusée, avec le temps d'attente restant")
        void tropTot() {
            assertThatThrownBy(() -> precedente.exigerIntervalleRespectePar(position(DEMANDE, RECUE_LE)))
                .isInstanceOfSatisfying(PublicationTropFrequenteException.class,
                    trop -> assertThat(trop.getAttente()).isEqualTo(Duration.ofSeconds(2)));
            assertThatThrownBy(() -> precedente.exigerIntervalleRespectePar(position(DEMANDE, RECUE_LE.plusNanos(1_999_999_000))))
                .isInstanceOfSatisfying(PublicationTropFrequenteException.class,
                    trop -> assertThat(trop.getAttente()).isEqualTo(Duration.ofNanos(1_000)));
        }

        @Test
        @DisplayName("2 s après exactement, ou plus : acceptée")
        void aTemps() {
            assertThatCode(() -> precedente.exigerIntervalleRespectePar(position(DEMANDE, RECUE_LE.plusSeconds(2))))
                .doesNotThrowAnyException();
            assertThatCode(() -> precedente.exigerIntervalleRespectePar(position(DEMANDE, RECUE_LE.plusMinutes(5))))
                .doesNotThrowAnyException();
        }

        @Test
        @DisplayName("horloge du serveur recalée en arrière : la précédente semble future, le suivi n'est pas bloqué")
        void horlogeQuiRecule() {
            assertThatCode(() -> precedente.exigerIntervalleRespectePar(position(DEMANDE, RECUE_LE.minusMinutes(30))))
                .doesNotThrowAnyException();
            assertThatCode(() -> precedente.exigerIntervalleRespectePar(position(DEMANDE, RECUE_LE.minusNanos(1_000))))
                .doesNotThrowAnyException();
        }

        @Test
        @DisplayName("deux demandes différentes : erreur de programmation, pas un refus")
        void autreDemande() {
            assertThatThrownBy(() -> precedente.exigerIntervalleRespectePar(position(AUTRE_DEMANDE, RECUE_LE.plusMinutes(1))))
                .isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Nested
    @DisplayName("exigerLeClient(demande, utilisateur) : seul le client suit la position")
    class Suivre {

        @ParameterizedTest(name = "demande {0}")
        @EnumSource(StatutDemande.class)
        @DisplayName("le client de la demande la suit, quel que soit son statut (rien n'est publié hors intervention)")
        void leClientSuit(StatutDemande statut) {
            assertThatCode(() -> PositionSuivi.exigerLeClient(demande(statut), CLIENT)).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("le prestataire ne suit pas sa propre position : un jeton volé ne permet pas de le pister")
        void prestataireRefuse() {
            assertThatThrownBy(() -> PositionSuivi.exigerLeClient(demande(StatutDemande.EN_COURS), PRESTATAIRE))
                .isInstanceOf(AccesSuiviRefuseException.class)
                .hasMessage("Seul le client de la demande suit la position du prestataire");
        }

        @Test
        @DisplayName("un tiers, ou un utilisateur absent, est refusé comme si la demande n'existait pas")
        void tiersRefuse() {
            assertThatThrownBy(() -> PositionSuivi.exigerLeClient(demande(StatutDemande.EN_COURS), TIERS))
                .isInstanceOf(AccesSuiviRefuseException.class)
                .hasMessage("Demande inaccessible");
            assertThatThrownBy(() -> PositionSuivi.exigerLeClient(demande(StatutDemande.EN_COURS), null))
                .isInstanceOf(AccesSuiviRefuseException.class)
                .hasMessage("Demande inaccessible");
        }
    }

    @Nested
    @DisplayName("expiration : 4 h après la réception par le serveur")
    class Expiration {

        private final PositionSuivi position = position(DEMANDE, RECUE_LE);

        @Test
        @DisplayName("valable jusqu'à 4 h moins une microseconde, expirée à 4 h exactement")
        void bornes() {
            assertThat(position.expireLe()).isEqualTo(RECUE_LE.plusHours(4));
            assertThat(position.estExpiree(RECUE_LE)).isFalse();
            assertThat(position.estExpiree(RECUE_LE.plusHours(4).minusNanos(1_000))).isFalse();
            assertThat(position.estExpiree(RECUE_LE.plusHours(4))).isTrue();
            assertThat(position.estExpiree(RECUE_LE.plusDays(3))).isTrue();
        }

        @Test
        @DisplayName("limite de conservation : une position reçue à cet instant ou avant est expirée, la suivante non")
        void limiteDeConservation() {
            LocalDateTime limite = PositionSuivi.limiteDeConservation(MAINTENANT);

            assertThat(limite).isEqualTo(MAINTENANT.minusHours(4));
            assertThat(position(DEMANDE, limite).estExpiree(MAINTENANT)).isTrue();
            assertThat(position(DEMANDE, limite.plusNanos(1)).estExpiree(MAINTENANT)).isFalse();
        }
    }

    @Nested
    @DisplayName("estVisible(demande, maintenant) : ce que le client peut encore voir")
    class Visibilite {

        private final PositionSuivi position = position(DEMANDE, RECUE_LE);

        @Test
        @DisplayName("demande EN_COURS et position de moins de 4 h : visible")
        void visible() {
            assertThat(position.estVisible(demande(StatutDemande.EN_COURS), RECUE_LE.plusHours(4).minusNanos(1_000))).isTrue();
        }

        @Test
        @DisplayName("position expirée : invisible, même si la purge ne l'a pas encore effacée")
        void expiree() {
            assertThat(position.estVisible(demande(StatutDemande.EN_COURS), RECUE_LE.plusHours(4))).isFalse();
        }

        @ParameterizedTest(name = "demande {0}")
        @EnumSource(value = StatutDemande.class, names = "EN_COURS", mode = EnumSource.Mode.EXCLUDE)
        @DisplayName("demande hors intervention : invisible, même récente")
        void horsIntervention(StatutDemande statut) {
            assertThat(position.estVisible(demande(statut), RECUE_LE)).isFalse();
        }

        @Test
        @DisplayName("position d'une autre demande : erreur de programmation")
        void autreDemande() {
            Demande autre = demande(StatutDemande.EN_COURS).toBuilder().id(AUTRE_DEMANDE).build();

            assertThatThrownBy(() -> position.estVisible(autre, RECUE_LE)).isInstanceOf(IllegalArgumentException.class);
        }
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(StatutDemande.class)
    @DisplayName("le suivi n'est actif que pendant l'intervention (EN_COURS)")
    void suiviActif(StatutDemande statut) {
        assertThat(PositionSuivi.suiviActif(statut)).isEqualTo(statut == StatutDemande.EN_COURS);
    }

    @Test
    @DisplayName("toString ne contient pas les coordonnées : une position ne finit pas dans un journal par mégarde")
    void toStringSansCoordonnees() {
        String texte = new PositionSuivi(DEMANDE, new GeoLocation(5.33641, -4.02671), RECUE_LE).toString();

        assertThat(texte).contains(DEMANDE.toString()).doesNotContain("5.33641").doesNotContain("4.02671");
    }

    @Test
    @DisplayName("reconstitution : aucun champ ne peut manquer")
    void champsObligatoires() {
        GeoLocation point = new GeoLocation(5.3, -4.0);

        assertThatThrownBy(() -> new PositionSuivi(null, point, RECUE_LE)).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new PositionSuivi(DEMANDE, null, RECUE_LE)).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new PositionSuivi(DEMANDE, point, null)).isInstanceOf(NullPointerException.class);
    }

    private static PositionSuivi position(UUID demandeId, LocalDateTime recueLe) {
        return new PositionSuivi(demandeId, new GeoLocation(5.3364, -4.0267), recueLe);
    }

    private static Demande demande(StatutDemande statut) {
        return Demande.builder()
            .id(DEMANDE)
            .clientId(CLIENT)
            .prestataireId(PRESTATAIRE)
            .categorie(CategorieService.PLOMBERIE)
            .titre("Fuite sous l'évier")
            .statut(statut)
            .build();
    }
}
