package com.kartier.application.service;

import com.kartier.application.fake.HorlogeDeTest;
import com.kartier.application.fake.InMemoryConversationStore;
import com.kartier.application.fake.InMemoryStockageMessageVocal;
import com.kartier.application.fake.MessagesVocaux;
import com.kartier.application.port.in.EnvoyerMessageVocalUseCase.Command;
import com.kartier.domain.exception.AccesConversationRefuseException;
import com.kartier.domain.exception.MessageVocalInvalideException;
import com.kartier.domain.exception.MessageVocalTropVolumineuxException;
import com.kartier.domain.model.Conversation;
import com.kartier.domain.model.Message;
import com.kartier.domain.model.TypeMessage;
import com.kartier.domain.model.audio.FormatAudio;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Envoi d'un message vocal (#12) : seul un participant envoie ; tout est contrôlé (accès, puis fichier) avant
 * d'écrire le fichier ; le message enregistré référence le fichier par la clé du stockage, avec le format et la durée
 * mesurés par le serveur, daté par l'horloge de l'application.
 */
class EnvoyerMessageVocalServiceTest {

    private static final UUID CONVERSATION = UUID.randomUUID();
    private static final UUID CLIENT = UUID.randomUUID();
    private static final UUID PRESTATAIRE = UUID.randomUUID();
    private static final LocalDateTime MAINTENANT = LocalDateTime.of(2026, 12, 25, 10, 15, 30, 123_456_789);

    private InMemoryConversationStore conversations;
    private InMemoryStockageMessageVocal stockage;
    private EnvoyerMessageVocalService service;

    @BeforeEach
    void setUp() {
        conversations = new InMemoryConversationStore();
        stockage = new InMemoryStockageMessageVocal();
        service = new EnvoyerMessageVocalService(conversations, stockage, new HorlogeDeTest(MAINTENANT));
        conversations.existe(Conversation.builder().id(CONVERSATION).clientId(CLIENT).prestataireId(PRESTATAIRE)
            .createdAt(LocalDateTime.of(2026, 12, 1, 9, 0)).build());
    }

    @Test
    @DisplayName("le fichier est stocké tel quel ; le message AUDIO référence sa clé, avec format et durée mesurés, sans texte")
    void envoie() {
        conversations.nomme(CLIENT, "Awa Cliente");
        byte[] ogg = MessagesVocaux.oggOpus(Duration.ofMillis(12_340));

        Message envoye = service.execute(new Command(CONVERSATION, CLIENT, ogg));

        assertThat(stockage.enregistrements()).hasSize(1);
        String cle = stockage.enregistrements().get(0);
        assertThat(stockage.contenu(cle)).isEqualTo(ogg);
        assertThat(conversations.envoyes()).singleElement().isSameAs(envoye);
        assertThat(envoye.getId()).isNotNull();
        assertThat(envoye.getType()).isEqualTo(TypeMessage.AUDIO);
        assertThat(envoye.getContenu()).isNull();
        assertThat(envoye.getAudio().cle()).isEqualTo(cle);
        assertThat(envoye.getAudio().format()).isEqualTo(FormatAudio.OGG);
        assertThat(envoye.getAudio().duree()).isEqualTo(Duration.ofMillis(12_340));
        assertThat(envoye.getConversationId()).isEqualTo(CONVERSATION);
        assertThat(envoye.getAuteurId()).isEqualTo(CLIENT);
        assertThat(envoye.getAuteurNom()).isEqualTo("Awa Cliente");
        assertThat(envoye.isLu()).isFalse();
    }

    @Test
    @DisplayName("daté par l'horloge de l'application, à la microseconde (précision de la base)")
    void date() {
        Message envoye = service.execute(new Command(CONVERSATION, CLIENT, MessagesVocaux.m4a(Duration.ofSeconds(2))));

        assertThat(envoye.getCreatedAt()).isEqualTo(LocalDateTime.of(2026, 12, 25, 10, 15, 30, 123_456_000));
    }

    @Test
    @DisplayName("M4A et MP3 aussi ; le prestataire, autre participant, envoie aussi")
    void autresFormatsEtPrestataire() {
        Message m4a = service.execute(new Command(CONVERSATION, PRESTATAIRE, MessagesVocaux.m4a(Duration.ofSeconds(59))));
        Message mp3 = service.execute(new Command(CONVERSATION, CLIENT, MessagesVocaux.mp3(Duration.ofMillis(9_600))));

        assertThat(m4a.getAuteurId()).isEqualTo(PRESTATAIRE);
        assertThat(m4a.getAudio().format()).isEqualTo(FormatAudio.M4A);
        assertThat(m4a.getAudio().duree()).isEqualTo(Duration.ofSeconds(59));
        assertThat(mp3.getAudio().format()).isEqualTo(FormatAudio.MP3);
        assertThat(mp3.getAudio().duree()).isEqualTo(Duration.ofMillis(9_600));
        assertThat(stockage.enregistrements()).hasSize(2);
    }

    @Test
    @DisplayName("un tiers ne peut pas envoyer : refus, aucun fichier écrit, aucun message enregistré")
    void tiersRefuse() {
        assertThatThrownBy(() -> service.execute(new Command(CONVERSATION, UUID.randomUUID(), MessagesVocaux.oggOpus(Duration.ofSeconds(1)))))
            .isInstanceOf(AccesConversationRefuseException.class);

        assertThat(stockage.enregistrements()).isEmpty();
        assertThat(conversations.envoyes()).isEmpty();
    }

    @Test
    @DisplayName("conversation inexistante : même refus qu'un tiers, rien n'est écrit")
    void conversationInexistante() {
        assertThatThrownBy(() -> service.execute(new Command(UUID.randomUUID(), CLIENT, MessagesVocaux.oggOpus(Duration.ofSeconds(1)))))
            .isInstanceOf(AccesConversationRefuseException.class)
            .hasMessage("Conversation inaccessible");

        assertThat(stockage.enregistrements()).isEmpty();
        assertThat(conversations.envoyes()).isEmpty();
    }

    @Test
    @DisplayName("un tiers qui envoie un fichier invalide reçoit le refus d'accès, pas l'avis sur son fichier")
    void accesAvantLeFichier() {
        assertThatThrownBy(() -> service.execute(new Command(CONVERSATION, UUID.randomUUID(), MessagesVocaux.executable())))
            .isInstanceOf(AccesConversationRefuseException.class);
    }

    @Test
    @DisplayName("fichier refusé (exécutable, trop long, vide, trop gros) : aucun fichier écrit, aucun message enregistré")
    void fichierRefuse() {
        assertThatThrownBy(() -> service.execute(new Command(CONVERSATION, CLIENT, MessagesVocaux.executable())))
            .isInstanceOf(MessageVocalInvalideException.class);
        assertThatThrownBy(() -> service.execute(new Command(CONVERSATION, CLIENT, MessagesVocaux.oggOpus(Duration.ofSeconds(61)))))
            .isInstanceOf(MessageVocalInvalideException.class)
            .hasMessageStartingWith("Le message vocal dépasse 60 secondes");
        assertThatThrownBy(() -> service.execute(new Command(CONVERSATION, CLIENT, new byte[0])))
            .isInstanceOf(MessageVocalInvalideException.class);
        assertThatThrownBy(() -> service.execute(new Command(CONVERSATION, CLIENT, new byte[2 * 1024 * 1024 + 1])))
            .isInstanceOf(MessageVocalTropVolumineuxException.class);

        assertThat(stockage.enregistrements()).isEmpty();
        assertThat(conversations.envoyes()).isEmpty();
    }
}
