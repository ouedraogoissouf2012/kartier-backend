package com.kartier.application.service;

import com.kartier.application.fake.CanalEnregistrant;
import com.kartier.application.fake.HorlogeDeTest;
import com.kartier.application.fake.InMemoryEscaladeNotifications;
import com.kartier.application.fake.InMemoryEscaladeNotifications.Entree;
import com.kartier.application.fake.InMemoryEscaladeNotifications.Tentative;
import com.kartier.application.fake.InMemoryPreferencesNotification;
import com.kartier.application.port.in.EscaladerNotificationUseCase.Resultat;
import com.kartier.application.port.out.CanalNotificationPort;
import com.kartier.domain.model.notification.CanalNotification;
import com.kartier.domain.model.notification.MessageANotifier;
import com.kartier.domain.model.notification.PreferencesNotification;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Montée d'un barreau de la cascade (#39) : le canal que le domaine désigne est tenté une fois, la tentative est
 * tracée quelle qu'en soit l'issue, et rien n'est envoyé deux fois.
 */
class EscaladerNotificationServiceTest {

    private static final UUID DESTINATAIRE = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID NOTIFICATION = UUID.fromString("22222222-2222-2222-2222-222222222222");
    private static final LocalDateTime CREEE_LE = LocalDateTime.of(2027, 1, 2, 10, 0);

    private InMemoryPreferencesNotification preferences;
    private InMemoryEscaladeNotifications boite;
    private CanalEnregistrant push;
    private CanalEnregistrant sms;
    private CanalEnregistrant whatsapp;
    private HorlogeDeTest horloge;
    private EscaladerNotificationService service;

    @BeforeEach
    void setUp() {
        preferences = new InMemoryPreferencesNotification();
        boite = new InMemoryEscaladeNotifications(preferences);
        push = CanalEnregistrant.quiAccepte(CanalNotification.PUSH, "push-1");
        sms = CanalEnregistrant.quiAccepte(CanalNotification.SMS, "sms-1");
        whatsapp = CanalEnregistrant.quiAccepte(CanalNotification.WHATSAPP, "wa-1");
        horloge = new HorlogeDeTest(CREEE_LE);
        service = new EscaladerNotificationService(boite, boite, List.of(push, sms, whatsapp), horloge);
        boite.existe(new Entree(NOTIFICATION, DESTINATAIRE, "Nouvelle demande",
            "Un client vous a adresse une demande", CREEE_LE, null));
    }

    private static LocalDateTime apres(int pas) {
        return CREEE_LE.plus(CanalNotification.PAS_D_ESCALADE.multipliedBy(pas));
    }

    @Test
    @DisplayName("des la creation : le push est tente, avec le texte de la notification, et trace")
    void pushImmediat() {
        Resultat resultat = service.execute(NOTIFICATION);

        assertThat(resultat.canal()).contains(CanalNotification.PUSH);
        assertThat(resultat.envoye()).isTrue();
        assertThat(resultat.detail()).isEqualTo("push-1");
        assertThat(push.envoyes()).singleElement().satisfies(message -> {
            assertThat(message.notificationId()).as("reference d'idempotence").isEqualTo(NOTIFICATION);
            assertThat(message.destinataireId()).isEqualTo(DESTINATAIRE);
            assertThat(message.titre()).isEqualTo("Nouvelle demande");
        });
        assertThat(boite.tentatives()).singleElement().satisfies(tentative -> {
            assertThat(tentative.canal()).isEqualTo(CanalNotification.PUSH);
            assertThat(tentative.issue()).isEqualTo("ENVOYE");
            assertThat(tentative.detail()).isEqualTo("push-1");
        });
        assertThat(sms.envoyes()).isEmpty();
        assertThat(whatsapp.envoyes()).isEmpty();
    }

    @Test
    @DisplayName("un seul barreau par appel : le SMS attend le passage suivant")
    void unSeulBarreauParAppel() {
        service.execute(NOTIFICATION);
        horloge.regler(apres(1));

        Resultat second = service.execute(NOTIFICATION);

        assertThat(second.canal()).contains(CanalNotification.SMS);
        assertThat(push.envoyes()).as("le push n'est pas retente").hasSize(1);
        assertThat(sms.envoyes()).hasSize(1);
        assertThat(whatsapp.envoyes()).isEmpty();
    }

    @Test
    @DisplayName("toute la cascade, barreau par barreau, puis plus rien")
    void cascadeComplete() {
        service.execute(NOTIFICATION);
        horloge.regler(apres(1));
        service.execute(NOTIFICATION);
        horloge.regler(apres(2));
        service.execute(NOTIFICATION);

        assertThat(boite.tentatives()).extracting(Tentative::canal).containsExactly(
            CanalNotification.PUSH, CanalNotification.SMS, CanalNotification.WHATSAPP);

        horloge.regler(apres(3));
        assertThat(service.execute(NOTIFICATION).canal()).isEmpty();
        assertThat(boite.tentatives()).hasSize(3);
    }

    @Test
    @DisplayName("notification ouverte : rien n'est envoye, rien n'est trace")
    void notificationOuverte() {
        boite.ouverte(NOTIFICATION, CREEE_LE.plusMinutes(1));
        horloge.regler(apres(2));

        Resultat resultat = service.execute(NOTIFICATION);

        assertThat(resultat.canal()).isEmpty();
        assertThat(boite.tentatives()).isEmpty();
        assertThat(push.envoyes()).isEmpty();
    }

    @Test
    @DisplayName("notification disparue entre la file et l'escalade : rien a faire, sans erreur")
    void notificationDisparue() {
        assertThat(service.execute(UUID.randomUUID()).canal()).isEmpty();
        assertThat(boite.tentatives()).isEmpty();
    }

    @Test
    @DisplayName("canal refuse : il est saute, et la cascade reprend au suivant une fois son delai ecoule")
    void canalRefuse() {
        preferences.existe(PreferencesNotification.parDefaut(DESTINATAIRE)
            .avec(CanalNotification.PUSH, false));

        assertThat(service.execute(NOTIFICATION).canal()).as("le push est refuse, le SMS pas encore du").isEmpty();
        horloge.regler(apres(1));
        assertThat(service.execute(NOTIFICATION).canal()).contains(CanalNotification.SMS);
        assertThat(push.envoyes()).isEmpty();
    }

    /**
     * Une tentative compte même quand le fournisseur n'a rien envoyé : sans cela, un canal durablement indisponible
     * serait retenté à chaque passage et bloquerait la montée de la cascade.
     */
    @Test
    @DisplayName("canal indisponible : la tentative est tracee, et la cascade monte quand meme")
    void canalIndisponible() {
        push.repond(new CanalNotificationPort.Indisponible("aucun fournisseur configure"));

        Resultat resultat = service.execute(NOTIFICATION);

        assertThat(resultat.canal()).contains(CanalNotification.PUSH);
        assertThat(resultat.envoye()).isFalse();
        assertThat(resultat.detail()).isEqualTo("aucun fournisseur configure");
        assertThat(boite.tentatives()).singleElement()
            .extracting(Tentative::issue).isEqualTo("INDISPONIBLE");

        horloge.regler(apres(1));
        assertThat(service.execute(NOTIFICATION).canal()).contains(CanalNotification.SMS);
    }

    @Test
    @DisplayName("canal sans adapter : la tentative est tracee indisponible, la cascade ne s'arrete pas")
    void canalSansAdapter() {
        service = new EscaladerNotificationService(boite, boite, List.of(sms, whatsapp), horloge);

        Resultat resultat = service.execute(NOTIFICATION);

        assertThat(resultat.canal()).contains(CanalNotification.PUSH);
        assertThat(resultat.envoye()).isFalse();
        assertThat(resultat.detail()).contains(CanalNotification.PUSH.libelle());
        assertThat(boite.tentatives()).singleElement().extracting(Tentative::issue).isEqualTo("INDISPONIBLE");
    }

    /**
     * La réservation précède l'envoi : une seconde instance qui escalade la même notification au même instant perd la
     * réservation et n'envoie rien. Ici, la réservation est déjà posée.
     */
    @Test
    @DisplayName("canal deja reserve par une autre instance : rien n'est envoye")
    void reservationPerdue() {
        boite.dejaTente(NOTIFICATION, CanalNotification.PUSH, CREEE_LE);

        assertThat(service.execute(NOTIFICATION).canal())
            .as("le push est deja reserve, le SMS n'est pas du")
            .isEmpty();
        assertThat(push.envoyes()).isEmpty();
    }

    @Test
    @DisplayName("hors de la fenetre d'escalade : rien n'est envoye, meme sans aucune tentative")
    void horsFenetre() {
        horloge.regler(CREEE_LE.plus(CanalNotification.FENETRE_D_ESCALADE).plusSeconds(1));

        assertThat(service.execute(NOTIFICATION).canal()).isEmpty();
        assertThat(boite.tentatives()).isEmpty();
    }

    /**
     * Deux adapters pour le même canal enverraient deux fois, ou l'un serait ignoré en silence. Le constater au
     * démarrage plutôt qu'en production.
     */
    @Test
    @DisplayName("deux adapters pour le meme canal : refuse des la construction")
    void deuxAdaptersPourUnCanal() {
        CanalEnregistrant autrePush = CanalEnregistrant.quiAccepte(CanalNotification.PUSH, "push-2");

        assertThatThrownBy(() -> new EscaladerNotificationService(boite, boite, List.of(push, autrePush), horloge))
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining(CanalNotification.PUSH.name());
    }

    @Test
    @DisplayName("le message transmis au canal ne porte jamais le numero ni le jeton d'appareil du destinataire")
    void messageSansDonneesDeContact() {
        service.execute(NOTIFICATION);

        MessageANotifier message = push.envoyes().get(0);
        assertThat(message.getClass().getRecordComponents())
            .extracting(java.lang.reflect.RecordComponent::getName)
            .containsExactly("notificationId", "destinataireId", "titre", "message");
    }
}
