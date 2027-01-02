package com.kartier.domain.model.notification;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.EnumSet;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Règle d'escalade d'une notification (#39) : push tout de suite, SMS après un pas, WhatsApp après deux — et rien
 * du tout dès que la notification est ouverte. C'est la seule classe qui décide quel canal vient ensuite ; la
 * planification ne fait qu'appliquer sa réponse.
 */
class EscaladeNotificationTest {

    private static final UUID UTILISATEUR = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID NOTIFICATION = UUID.fromString("22222222-2222-2222-2222-222222222222");
    private static final LocalDateTime CREEE_LE = LocalDateTime.of(2027, 1, 2, 10, 0);

    private static EtatEscalade etat(LocalDateTime lueLe, Set<CanalNotification> tentes,
                                     PreferencesNotification preferences) {
        return new EtatEscalade(NOTIFICATION, UTILISATEUR, CREEE_LE, lueLe, tentes, preferences);
    }

    private static EtatEscalade vierge() {
        return etat(null, EnumSet.noneOf(CanalNotification.class), PreferencesNotification.parDefaut(UTILISATEUR));
    }

    private static LocalDateTime apres(int pas) {
        return CREEE_LE.plus(CanalNotification.PAS_D_ESCALADE.multipliedBy(pas));
    }

    @Nested
    @DisplayName("montee de la cascade")
    class Montee {

        @Test
        @DisplayName("des la creation : le push, et lui seul")
        void pushImmediat() {
            assertThat(EscaladeNotification.prochainCanal(vierge(), CREEE_LE)).contains(CanalNotification.PUSH);
        }

        @Test
        @DisplayName("push tente, avant un pas : plus rien a faire pour l'instant")
        void apresLePushAvantLePas() {
            EtatEscalade apresPush = etat(null, EnumSet.of(CanalNotification.PUSH),
                PreferencesNotification.parDefaut(UTILISATEUR));

            assertThat(EscaladeNotification.prochainCanal(apresPush, apres(1).minusSeconds(1))).isEmpty();
        }

        @Test
        @DisplayName("push tente, un pas ecoule : le SMS ; deux pas : le WhatsApp")
        void smsPuisWhatsApp() {
            EtatEscalade apresPush = etat(null, EnumSet.of(CanalNotification.PUSH),
                PreferencesNotification.parDefaut(UTILISATEUR));
            EtatEscalade apresSms = etat(null, EnumSet.of(CanalNotification.PUSH, CanalNotification.SMS),
                PreferencesNotification.parDefaut(UTILISATEUR));

            assertThat(EscaladeNotification.prochainCanal(apresPush, apres(1))).contains(CanalNotification.SMS);
            assertThat(EscaladeNotification.prochainCanal(apresSms, apres(1))).isEmpty();
            assertThat(EscaladeNotification.prochainCanal(apresSms, apres(2))).contains(CanalNotification.WHATSAPP);
        }

        @Test
        @DisplayName("toute la cascade tentee : l'escalade s'arrete, elle ne recommence jamais")
        void cascadeEpuisee() {
            EtatEscalade tout = etat(null, EnumSet.of(CanalNotification.PUSH, CanalNotification.SMS,
                CanalNotification.WHATSAPP), PreferencesNotification.parDefaut(UTILISATEUR));

            assertThat(EscaladeNotification.prochainCanal(tout, apres(100))).isEmpty();
        }

        /**
         * Un canal déjà tenté ne se retente pas, quelle qu'ait été l'issue de cette tentative : sans cela, un canal
         * non configuré serait retenté à chaque passage de la planification et bloquerait la montée de la cascade.
         */
        @Test
        @DisplayName("la cascade monte meme si un canal n'a rien pu envoyer : une tentative compte")
        void uneTentativeCompteMemeEnEchec() {
            EtatEscalade pushEnEchec = etat(null, EnumSet.of(CanalNotification.PUSH),
                PreferencesNotification.parDefaut(UTILISATEUR));

            assertThat(EscaladeNotification.prochainCanal(pushEnEchec, apres(1))).contains(CanalNotification.SMS);
        }

        /**
         * Un retard de la planification ne saute pas de barreau : la cascade reste ordonnée, un barreau par passage.
         * Elle rattrape donc son retard en quelques passages plutôt que d'envoyer trois messages d'un coup.
         */
        @Test
        @DisplayName("rien n'a ete tente et deux pas sont ecoules : le push d'abord, pas le WhatsApp")
        void retardDeLaPlanification() {
            assertThat(EscaladeNotification.prochainCanal(vierge(), apres(2))).contains(CanalNotification.PUSH);
        }
    }

    @Nested
    @DisplayName("arrets de la cascade")
    class Arrets {

        @Test
        @DisplayName("notification ouverte : plus aucun canal, quel que soit le temps ecoule")
        void notificationOuverte() {
            EtatEscalade ouverte = etat(CREEE_LE.plusMinutes(5), EnumSet.of(CanalNotification.PUSH),
                PreferencesNotification.parDefaut(UTILISATEUR));

            assertThat(EscaladeNotification.prochainCanal(ouverte, apres(3))).isEmpty();
        }

        @Test
        @DisplayName("ouverte avant meme le push : rien n'est envoye du tout")
        void ouverteAvantLePush() {
            EtatEscalade ouverte = etat(CREEE_LE, EnumSet.noneOf(CanalNotification.class),
                PreferencesNotification.parDefaut(UTILISATEUR));

            assertThat(EscaladeNotification.prochainCanal(ouverte, CREEE_LE)).isEmpty();
        }

        @Test
        @DisplayName("un canal refuse est saute, la cascade passe au suivant")
        void canalRefuseSaute() {
            PreferencesNotification sansPush = PreferencesNotification.parDefaut(UTILISATEUR)
                .avec(CanalNotification.PUSH, false);
            EtatEscalade etat = etat(null, EnumSet.noneOf(CanalNotification.class), sansPush);

            assertThat(EscaladeNotification.prochainCanal(etat, CREEE_LE))
                .as("le push est refuse, et le SMS n'est pas encore du")
                .isEmpty();
            assertThat(EscaladeNotification.prochainCanal(etat, apres(1))).contains(CanalNotification.SMS);
        }

        @Test
        @DisplayName("toute l'escalade refusee : la notification reste dans la boite, et rien n'en sort")
        void toutRefuse() {
            PreferencesNotification rien = PreferencesNotification.parDefaut(UTILISATEUR)
                .avec(CanalNotification.PUSH, false)
                .avec(CanalNotification.SMS, false)
                .avec(CanalNotification.WHATSAPP, false);

            assertThat(EscaladeNotification.prochainCanal(
                etat(null, EnumSet.noneOf(CanalNotification.class), rien), apres(5))).isEmpty();
        }

        /**
         * Sans cette fenêtre, la mise en service de #39 aurait relancé par SMS et par WhatsApp chaque notification
         * non lue depuis des mois, et un arrêt prolongé de la planification produirait la même salve au redémarrage.
         */
        @Test
        @DisplayName("au-dela de la fenetre d'escalade : plus rien, meme si aucun canal n'a ete tente")
        void horsFenetre() {
            LocalDateTime dansLaFenetre = CREEE_LE.plus(CanalNotification.FENETRE_D_ESCALADE);
            LocalDateTime apresLaFenetre = dansLaFenetre.plusSeconds(1);

            assertThat(EscaladeNotification.prochainCanal(vierge(), dansLaFenetre))
                .as("la borne de la fenetre est incluse")
                .contains(CanalNotification.PUSH);
            assertThat(EscaladeNotification.prochainCanal(vierge(), apresLaFenetre)).isEmpty();
            assertThat(EscaladeNotification.horsFenetre(vierge(), dansLaFenetre)).isFalse();
            assertThat(EscaladeNotification.horsFenetre(vierge(), apresLaFenetre)).isTrue();
        }

        @Test
        @DisplayName("la fenetre est large devant le dernier barreau : toute la cascade y tient")
        void laFenetreContientLaCascade() {
            assertThat(CanalNotification.FENETRE_D_ESCALADE)
                .isGreaterThan(CanalNotification.WHATSAPP.delaiApresCreation());
        }

        @Test
        @DisplayName("la boite de reception n'est jamais un canal d'escalade")
        void inAppJamaisEscalade() {
            assertThat(EscaladeNotification.prochainCanal(vierge(), CREEE_LE))
                .isNotEqualTo(java.util.Optional.of(CanalNotification.IN_APP));
            EtatEscalade toutSaufInApp = etat(null, EnumSet.of(CanalNotification.PUSH, CanalNotification.SMS,
                CanalNotification.WHATSAPP), PreferencesNotification.parDefaut(UTILISATEUR));
            assertThat(EscaladeNotification.prochainCanal(toutSaufInApp, apres(9))).isEmpty();
        }
    }

    @Test
    @DisplayName("une notification dont la cascade est finie ou arretee n'a plus rien a escalader")
    void escaladeTerminee() {
        EtatEscalade ouverte = etat(CREEE_LE.plusMinutes(1), EnumSet.noneOf(CanalNotification.class),
            PreferencesNotification.parDefaut(UTILISATEUR));
        EtatEscalade epuisee = etat(null, EnumSet.of(CanalNotification.PUSH, CanalNotification.SMS,
            CanalNotification.WHATSAPP), PreferencesNotification.parDefaut(UTILISATEUR));

        assertThat(ouverte.escaladeTerminee()).isTrue();
        assertThat(epuisee.escaladeTerminee()).isTrue();
        assertThat(vierge().escaladeTerminee()).isFalse();
    }
}
