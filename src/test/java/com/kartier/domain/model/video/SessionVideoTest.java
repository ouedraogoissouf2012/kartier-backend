package com.kartier.domain.model.video;

import com.kartier.domain.exception.AccesSessionVideoRefuseException;
import com.kartier.domain.exception.CodeRefus;
import com.kartier.domain.exception.ConflitSessionVideoException;
import com.kartier.domain.exception.ReponseSessionVideoInvalideException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Cycle de vie d'une session de consultation vidéo (#40) : proposée par un participant de la demande, rejointe ou
 * refusée par l'autre, puis terminée. Instances immuables : chaque transition rend une nouvelle session.
 *
 * <p>Le cœur du critère « seuls le client et le prestataire de la demande peuvent rejoindre » est ici : l'appartenance
 * est tranchée par le domaine, et un tiers reçoit le même refus qu'un participant dont l'état ne permet pas l'action
 * — l'API n'apprend rien à qui n'a rien à y faire.
 */
class SessionVideoTest {

    private static final UUID SESSION = UUID.fromString("00000000-0000-0000-0000-0000000000a1");
    private static final UUID DEMANDE = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID CLIENT = UUID.fromString("22222222-2222-2222-2222-222222222222");
    private static final UUID PRESTATAIRE = UUID.fromString("33333333-3333-3333-3333-333333333333");
    private static final UUID TIERS = UUID.fromString("44444444-4444-4444-4444-444444444444");
    private static final LocalDateTime T0 = LocalDateTime.of(2027, 1, 2, 10, 0);

    /** Telle que la persistance la rend : proposee puis dotee de son identifiant (SaveSessionVideoPort#ouvrir). */
    private static SessionVideo proposee() {
        return SessionVideo.proposer(DEMANDE, CLIENT, PRESTATAIRE, T0).toBuilder().id(SESSION).build();
    }

    @Nested
    @DisplayName("proposition")
    class Proposition {

        @Test
        @DisplayName("un participant propose une session : elle attend la reponse de l'autre")
        void propositionInitiale() {
            SessionVideo session = proposee();

            assertThat(session.getId()).isEqualTo(SESSION);
            assertThat(session.getDemandeId()).isEqualTo(DEMANDE);
            assertThat(session.getInitiateurId()).isEqualTo(CLIENT);
            assertThat(session.getDestinataireId()).isEqualTo(PRESTATAIRE);
            assertThat(session.getStatut()).isEqualTo(StatutSessionVideo.PROPOSEE);
            assertThat(session.getProposeeLe()).isEqualTo(T0);
            assertThat(session.getRejointeLe()).isNull();
            assertThat(session.getCloseLe()).isNull();
        }

        @Test
        @DisplayName("une session fraichement proposee n'a pas encore d'identifiant : la persistance le lui donne")
        void identifiantAttribueALEcriture() {
            assertThat(SessionVideo.proposer(DEMANDE, CLIENT, PRESTATAIRE, T0).getId()).isNull();
        }

        @Test
        @DisplayName("une session avec soi-meme n'a pas de sens : elle est refusee")
        void sessionAvecSoiMeme() {
            assertThatThrownBy(() -> SessionVideo.proposer(DEMANDE, CLIENT, CLIENT, T0))
                .isInstanceOf(IllegalArgumentException.class);
        }

        @Test
        @DisplayName("les dates sont tronquees a la microseconde : ce qui est rendu est ce qui sera relu")
        void datesTronqueesCommeEnBase() {
            LocalDateTime tropPrecis = LocalDateTime.of(2027, 1, 2, 10, 0, 0, 123_456_789);

            SessionVideo session = SessionVideo.proposer(DEMANDE, CLIENT, PRESTATAIRE, tropPrecis);

            assertThat(session.getProposeeLe()).isEqualTo(tropPrecis.truncatedTo(ChronoUnit.MICROS));
        }
    }

    @Nested
    @DisplayName("reponse du destinataire")
    class Reponse {

        @Test
        @DisplayName("le destinataire rejoint : la session passe en cours et la date est conservee")
        void rejoindre() {
            LocalDateTime rejointeLe = T0.plusSeconds(20);

            SessionVideo enCours = proposee().rejoindre(PRESTATAIRE, rejointeLe);

            assertThat(enCours.getStatut()).isEqualTo(StatutSessionVideo.EN_COURS);
            assertThat(enCours.getRejointeLe()).isEqualTo(rejointeLe);
            assertThat(enCours.getProposeeLe()).as("la proposition ne bouge pas").isEqualTo(T0);
        }

        @Test
        @DisplayName("le destinataire refuse : la session est close, sans date de participation")
        void refuser() {
            SessionVideo refusee = proposee().refuser(PRESTATAIRE, T0.plusSeconds(10));

            assertThat(refusee.getStatut()).isEqualTo(StatutSessionVideo.REFUSEE);
            assertThat(refusee.getCloseLe()).isEqualTo(T0.plusSeconds(10));
            assertThat(refusee.getRejointeLe()).isNull();
        }

        @Test
        @DisplayName("l'initiateur ne rejoint pas sa propre proposition : c'est l'autre qui repond")
        void initiateurNeRejointPas() {
            SessionVideo session = proposee();

            assertThatThrownBy(() -> session.rejoindre(CLIENT, T0.plusSeconds(5)))
                .isInstanceOf(AccesSessionVideoRefuseException.class);
            assertThatThrownBy(() -> session.refuser(CLIENT, T0.plusSeconds(5)))
                .isInstanceOf(AccesSessionVideoRefuseException.class);
        }

        @Test
        @DisplayName("un tiers ne rejoint pas : le refus est le meme que pour un etat impossible")
        void tiersNeRejointPas() {
            SessionVideo session = proposee();

            assertThatThrownBy(() -> session.rejoindre(TIERS, T0.plusSeconds(5)))
                .isInstanceOf(AccesSessionVideoRefuseException.class);
        }

        @Test
        @DisplayName("une session deja rejointe ne se rejoint pas deux fois, ni ne se refuse apres coup")
        void repondreDeuxFois() {
            SessionVideo enCours = proposee().rejoindre(PRESTATAIRE, T0.plusSeconds(20));

            assertThatThrownBy(() -> enCours.rejoindre(PRESTATAIRE, T0.plusSeconds(30)))
                .isInstanceOf(ConflitSessionVideoException.class)
                .hasFieldOrPropertyWithValue("code", CodeRefus.TRANSITION_SESSION_VIDEO_IMPOSSIBLE);
            assertThatThrownBy(() -> enCours.refuser(PRESTATAIRE, T0.plusSeconds(30)))
                .isInstanceOf(ConflitSessionVideoException.class);
        }

        /**
         * Une proposition sans réponse ne reste pas ouverte indéfiniment : sinon un participant verrait « appel en
         * cours » des heures après, et aucune autre session ne pourrait être ouverte sur la demande.
         */
        @Test
        @DisplayName("une proposition expiree ne se rejoint plus : la borne du delai est incluse")
        void propositionExpiree() {
            SessionVideo session = proposee();
            LocalDateTime limite = T0.plus(SessionVideo.DELAI_DE_REPONSE);

            assertThat(session.rejoindre(PRESTATAIRE, limite).getStatut()).isEqualTo(StatutSessionVideo.EN_COURS);
            assertThatThrownBy(() -> session.rejoindre(PRESTATAIRE, limite.plusSeconds(1)))
                .isInstanceOf(ConflitSessionVideoException.class)
                .hasFieldOrPropertyWithValue("code", CodeRefus.SESSION_VIDEO_EXPIREE);
        }

        @Test
        @DisplayName("l'expiration se lit sans transition : une proposition depassee n'est plus ouverte")
        void expirationLisible() {
            SessionVideo session = proposee();

            assertThat(session.expiree(T0.plus(SessionVideo.DELAI_DE_REPONSE))).isFalse();
            assertThat(session.expiree(T0.plus(SessionVideo.DELAI_DE_REPONSE).plusSeconds(1))).isTrue();
            assertThat(session.ouverte(T0.plus(SessionVideo.DELAI_DE_REPONSE).plusSeconds(1))).isFalse();
            assertThat(session.ouverte(T0)).isTrue();
        }

        @Test
        @DisplayName("une session en cours n'expire pas : seule une proposition sans reponse expire")
        void sessionEnCoursNExpirePas() {
            SessionVideo enCours = proposee().rejoindre(PRESTATAIRE, T0.plusSeconds(20));

            assertThat(enCours.expiree(T0.plusDays(1))).isFalse();
            assertThat(enCours.ouverte(T0.plusDays(1))).isTrue();
        }

        @Test
        @DisplayName("repondre est le point d'entree unique : EN_COURS rejoint, REFUSEE decline")
        void repondrePointDEntreeUnique() {
            LocalDateTime t = T0.plusSeconds(20);

            SessionVideo rejointe = proposee().repondre(PRESTATAIRE, StatutSessionVideo.EN_COURS, t);
            SessionVideo declinee = proposee().repondre(PRESTATAIRE, StatutSessionVideo.REFUSEE, t);

            assertThat(rejointe.getStatut()).isEqualTo(StatutSessionVideo.EN_COURS);
            assertThat(rejointe.getRejointeLe()).isEqualTo(t);
            assertThat(declinee.getStatut()).isEqualTo(StatutSessionVideo.REFUSEE);
            assertThat(declinee.getCloseLe()).isEqualTo(t);
        }

        @Test
        @DisplayName("une reponse n'est ni PROPOSEE ni TERMINEE : toute autre cible est une saisie invalide")
        void repondreCibleHorsReponse() {
            for (StatutSessionVideo cible : List.of(StatutSessionVideo.PROPOSEE, StatutSessionVideo.TERMINEE)) {
                assertThatThrownBy(() -> proposee().repondre(PRESTATAIRE, cible, T0.plusSeconds(20)))
                    .as("%s", cible)
                    .isInstanceOf(ReponseSessionVideoInvalideException.class);
            }
            assertThatThrownBy(() -> proposee().repondre(PRESTATAIRE, null, T0.plusSeconds(20)))
                .isInstanceOf(ReponseSessionVideoInvalideException.class);
        }

        @Test
        @DisplayName("la cible n'est examinee qu'apres l'appartenance : un tiers n'apprend rien")
        void appartenanceAvantLaCible() {
            assertThatThrownBy(() -> proposee().repondre(TIERS, StatutSessionVideo.TERMINEE, T0.plusSeconds(20)))
                .isInstanceOf(AccesSessionVideoRefuseException.class);
        }

    }

    @Nested
    @DisplayName("fin de la session")
    class Fin {

        @Test
        @DisplayName("chacun des deux participants peut terminer une session en cours")
        void terminerParLUnOuLAutre() {
            SessionVideo enCours = proposee().rejoindre(PRESTATAIRE, T0.plusSeconds(20));

            assertThat(enCours.terminer(CLIENT, T0.plusMinutes(5)).getStatut())
                .isEqualTo(StatutSessionVideo.TERMINEE);
            assertThat(enCours.terminer(PRESTATAIRE, T0.plusMinutes(5)).getCloseLe()).isEqualTo(T0.plusMinutes(5));
        }

        @Test
        @DisplayName("l'initiateur peut retirer sa proposition sans reponse : elle est terminee")
        void retirerSaProposition() {
            SessionVideo retiree = proposee().terminer(CLIENT, T0.plusSeconds(15));

            assertThat(retiree.getStatut()).isEqualTo(StatutSessionVideo.TERMINEE);
            assertThat(retiree.getRejointeLe()).isNull();
        }

        @Test
        @DisplayName("un tiers ne termine pas une session")
        void tiersNeTerminePas() {
            SessionVideo enCours = proposee().rejoindre(PRESTATAIRE, T0.plusSeconds(20));

            assertThatThrownBy(() -> enCours.terminer(TIERS, T0.plusMinutes(1)))
                .isInstanceOf(AccesSessionVideoRefuseException.class);
        }

        @Test
        @DisplayName("une session close ne se termine pas de nouveau")
        void terminerDeuxFois() {
            SessionVideo terminee = proposee().rejoindre(PRESTATAIRE, T0.plusSeconds(20))
                .terminer(CLIENT, T0.plusMinutes(5));

            assertThatThrownBy(() -> terminee.terminer(PRESTATAIRE, T0.plusMinutes(6)))
                .isInstanceOf(ConflitSessionVideoException.class)
                .hasFieldOrPropertyWithValue("code", CodeRefus.TRANSITION_SESSION_VIDEO_IMPOSSIBLE);
        }

        @Test
        @DisplayName("la duree d'une session n'existe qu'une fois rejointe et close")
        void duree() {
            SessionVideo enCours = proposee().rejoindre(PRESTATAIRE, T0.plusSeconds(20));

            assertThat(proposee().duree()).isEmpty();
            assertThat(enCours.duree()).as("pas encore close").isEmpty();
            assertThat(proposee().refuser(PRESTATAIRE, T0.plusSeconds(5)).duree())
                .as("refusee : jamais rejointe").isEmpty();
            assertThat(enCours.terminer(CLIENT, T0.plusSeconds(80)).duree())
                .contains(java.time.Duration.ofSeconds(60));
        }
    }

    @Nested
    @DisplayName("circulation des signaux")
    class Signaux {

        @Test
        @DisplayName("un signal d'un participant est destine a l'autre, jamais a lui-meme")
        void destinataireDuSignal() {
            SessionVideo enCours = proposee().rejoindre(PRESTATAIRE, T0.plusSeconds(20));

            assertThat(enCours.destinataireDuSignal(CLIENT, T0.plusSeconds(30))).isEqualTo(PRESTATAIRE);
            assertThat(enCours.destinataireDuSignal(PRESTATAIRE, T0.plusSeconds(30))).isEqualTo(CLIENT);
        }

        @Test
        @DisplayName("les signaux circulent des la proposition : l'offre precede la reponse")
        void signauxDesLaProposition() {
            assertThat(proposee().destinataireDuSignal(CLIENT, T0)).isEqualTo(PRESTATAIRE);
        }

        @Test
        @DisplayName("un tiers n'emet aucun signal")
        void tiersNEmetRien() {
            SessionVideo enCours = proposee().rejoindre(PRESTATAIRE, T0.plusSeconds(20));

            assertThatThrownBy(() -> enCours.destinataireDuSignal(TIERS, T0.plusSeconds(30)))
                .isInstanceOf(AccesSessionVideoRefuseException.class);
        }

        @Test
        @DisplayName("plus aucun signal ne circule apres la fin, ni apres un refus, ni apres expiration")
        void plusDeSignalApresLaFin() {
            SessionVideo terminee = proposee().rejoindre(PRESTATAIRE, T0.plusSeconds(20))
                .terminer(CLIENT, T0.plusMinutes(5));
            SessionVideo refusee = proposee().refuser(PRESTATAIRE, T0.plusSeconds(5));
            SessionVideo expiree = proposee();

            assertThatThrownBy(() -> terminee.destinataireDuSignal(CLIENT, T0.plusMinutes(6)))
                .isInstanceOf(ConflitSessionVideoException.class);
            assertThatThrownBy(() -> refusee.destinataireDuSignal(CLIENT, T0.plusSeconds(6)))
                .isInstanceOf(ConflitSessionVideoException.class);
            assertThatThrownBy(() -> expiree.destinataireDuSignal(CLIENT,
                T0.plus(SessionVideo.DELAI_DE_REPONSE).plusSeconds(1)))
                .isInstanceOf(ConflitSessionVideoException.class)
                .hasFieldOrPropertyWithValue("code", CodeRefus.SESSION_VIDEO_EXPIREE);
        }
    }

    /**
     * {@code toBuilder} recopie la session : un champ ajouté et oublié ici ferait disparaître sa valeur à la première
     * transition, sans qu'aucun autre test ne le voie.
     */
    @Test
    @DisplayName("toBuilder recopie tous les champs, y compris ceux ajoutes plus tard")
    void toBuilderRecopieTout() throws IllegalAccessException {
        SessionVideo terminee = proposee().rejoindre(PRESTATAIRE, T0.plusSeconds(20))
            .terminer(CLIENT, T0.plusMinutes(5));

        SessionVideo copie = terminee.toBuilder().build();

        List<Field> champs = Arrays.stream(SessionVideo.class.getDeclaredFields())
            .filter(champ -> !champ.isSynthetic() && !Modifier.isStatic(champ.getModifiers()))
            .toList();
        assertThat(champs).isNotEmpty();
        for (Field champ : champs) {
            champ.setAccessible(true);
            assertThat(champ.get(copie)).as("champ %s recopie", champ.getName()).isEqualTo(champ.get(terminee));
        }
    }
}
