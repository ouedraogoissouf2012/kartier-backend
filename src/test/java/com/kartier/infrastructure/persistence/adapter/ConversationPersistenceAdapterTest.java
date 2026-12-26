package com.kartier.infrastructure.persistence.adapter;

import com.kartier.domain.model.Conversation;
import com.kartier.domain.model.Message;
import com.kartier.domain.model.TypeMessage;
import com.kartier.domain.model.audio.FormatAudio;
import com.kartier.domain.model.audio.ReferenceAudio;
import com.kartier.infrastructure.persistence.entity.ConversationEntity;
import com.kartier.infrastructure.persistence.entity.MessageEntity;
import com.kartier.infrastructure.persistence.entity.UserEntity;
import com.kartier.infrastructure.persistence.repository.ConversationAvecNoms;
import com.kartier.infrastructure.persistence.repository.ConversationJpaRepository;
import com.kartier.infrastructure.persistence.repository.MessageAvecAuteur;
import com.kartier.infrastructure.persistence.repository.MessageJpaRepository;
import com.kartier.infrastructure.persistence.repository.UserJpaRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageRequest;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Adapter des conversations et des messages : chaque lecture passe par une requête qui rend les noms des participants, ou
 * de l'auteur, avec la ligne lue (#31) ; aucune ne lit un compte à part. Un nom introuvable s'affiche « Inconnu », comme
 * avant. Le nombre d'instructions réellement exécutées est mesuré par {@code ConversationPersistenceAdapterIT}.
 */
@ExtendWith(MockitoExtension.class)
class ConversationPersistenceAdapterTest {

    private static final UUID CONVERSATION = UUID.fromString("cccccccc-0000-0000-0000-00000000000c");
    private static final UUID DEMANDE = UUID.fromString("dddddddd-0000-0000-0000-000000000004");
    private static final UUID CLIENT = UUID.fromString("aaaaaaaa-0000-0000-0000-000000000001");
    private static final UUID PRESTATAIRE = UUID.fromString("bbbbbbbb-0000-0000-0000-000000000002");
    private static final UUID MESSAGE = UUID.fromString("eeeeeeee-0000-0000-0000-00000000000e");
    private static final LocalDateTime T = LocalDateTime.of(2026, 12, 20, 10, 0);

    @Mock
    private ConversationJpaRepository conversations;

    @Mock
    private MessageJpaRepository messages;

    @Mock
    private UserJpaRepository users;

    @InjectMocks
    private ConversationPersistenceAdapter adapter;

    @Test
    @DisplayName("conversations d'un utilisateur : la requête qui lit les noms, ordre et noms conservés")
    void parUtilisateur() {
        when(conversations.findAvecNomsByUserId(CLIENT)).thenReturn(List.of(
            new ConversationAvecNoms(conversation(), "Awa Kouassi", "Yao Plombier")));

        assertThat(adapter.findByUserId(CLIENT)).singleElement().usingRecursiveComparison()
            .isEqualTo(attendue("Awa Kouassi", "Yao Plombier"));
        verifyNoInteractions(users);
    }

    @Test
    @DisplayName("une conversation par identifiant : la requête qui lit les noms")
    void parIdentifiant() {
        when(conversations.findAvecNomsById(CONVERSATION))
            .thenReturn(Optional.of(new ConversationAvecNoms(conversation(), "Awa Kouassi", "Yao Plombier")));

        assertThat(adapter.findById(CONVERSATION)).get().usingRecursiveComparison()
            .isEqualTo(attendue("Awa Kouassi", "Yao Plombier"));
        verifyNoInteractions(users);
    }

    @Test
    @DisplayName("conversation existante d'un client et d'un prestataire : la requête qui lit les noms ; absente : vide")
    void existante() {
        when(conversations.findExistingAvecNoms(CLIENT, PRESTATAIRE, DEMANDE))
            .thenReturn(Optional.of(new ConversationAvecNoms(conversation(), "Awa Kouassi", "Yao Plombier")));
        when(conversations.findExistingAvecNoms(CLIENT, PRESTATAIRE, null)).thenReturn(Optional.empty());

        assertThat(adapter.findByClientAndPrestataire(CLIENT, PRESTATAIRE, DEMANDE)).get().usingRecursiveComparison()
            .isEqualTo(attendue("Awa Kouassi", "Yao Plombier"));
        assertThat(adapter.findByClientAndPrestataire(CLIENT, PRESTATAIRE, null)).isEmpty();
        verifyNoInteractions(users);
    }

    @Test
    @DisplayName("participant introuvable : « Inconnu », comme avant #31")
    void participantIntrouvable() {
        when(conversations.findAvecNomsById(CONVERSATION))
            .thenReturn(Optional.of(new ConversationAvecNoms(conversation(), null, null)));

        assertThat(adapter.findById(CONVERSATION)).get().usingRecursiveComparison()
            .isEqualTo(attendue("Inconnu", "Inconnu"));
        verifyNoInteractions(users);
    }

    @Test
    @DisplayName("messages d'une conversation : la page demandée, avec le nom de chaque auteur ; texte et vocal relus")
    void messagesDUneConversation() {
        when(messages.findAvecAuteurByConversationId(CONVERSATION, PageRequest.of(2, 20))).thenReturn(List.of(
            new MessageAvecAuteur(texte(), "Awa Kouassi"),
            new MessageAvecAuteur(vocal(), null)));

        List<Message> lus = adapter.findMessages(CONVERSATION, 2, 20);

        assertThat(lus).usingRecursiveFieldByFieldElementComparator().containsExactly(
            Message.builder().id(MESSAGE).conversationId(CONVERSATION).auteurId(CLIENT).auteurNom("Awa Kouassi")
                .contenu("Bonjour").lu(true).createdAt(T).build(),
            Message.builder().id(MESSAGE).conversationId(CONVERSATION).auteurId(PRESTATAIRE).auteurNom("Inconnu")
                .audio(new ReferenceAudio("6f1c2b0e-0000-4000-8000-000000000001", FormatAudio.M4A, Duration.ofMillis(3500)))
                .lu(false).createdAt(T.plusMinutes(1)).build());
        verifyNoInteractions(users);
    }

    @Test
    @DisplayName("un message par identifiant : la requête qui lit le nom de l'auteur ; absent : vide")
    void messageParIdentifiant() {
        when(messages.findAvecAuteurById(MESSAGE)).thenReturn(Optional.of(new MessageAvecAuteur(texte(), "Awa Kouassi")));
        UUID absent = UUID.randomUUID();
        when(messages.findAvecAuteurById(absent)).thenReturn(Optional.empty());

        assertThat(adapter.findMessageById(MESSAGE)).get().extracting(Message::getAuteurNom).isEqualTo("Awa Kouassi");
        assertThat(adapter.findMessageById(absent)).isEmpty();
        verifyNoInteractions(users);
    }

    @Test
    @DisplayName("nom de l'auteur d'un nouveau message : lu dans les comptes ; introuvable : « Inconnu »")
    void nomDeLAuteur() {
        when(users.findById(CLIENT)).thenReturn(Optional.of(UserEntity.builder().id(CLIENT).nom("Awa Kouassi").build()));
        when(users.findById(PRESTATAIRE)).thenReturn(Optional.empty());

        assertThat(adapter.findAuteurNom(CLIENT)).isEqualTo("Awa Kouassi");
        assertThat(adapter.findAuteurNom(PRESTATAIRE)).isEqualTo("Inconnu");
    }

    private static ConversationEntity conversation() {
        return ConversationEntity.builder()
            .id(CONVERSATION).demandeId(DEMANDE).clientId(CLIENT).prestataireId(PRESTATAIRE).createdAt(T)
            .build();
    }

    private static Conversation attendue(String clientNom, String prestataireNom) {
        return Conversation.builder()
            .id(CONVERSATION).demandeId(DEMANDE)
            .clientId(CLIENT).clientNom(clientNom)
            .prestataireId(PRESTATAIRE).prestataireNom(prestataireNom)
            .createdAt(T)
            .build();
    }

    private static MessageEntity texte() {
        return MessageEntity.builder()
            .id(MESSAGE).conversationId(CONVERSATION).auteurId(CLIENT).type(TypeMessage.TEXT).contenu("Bonjour")
            .lu(true).createdAt(T)
            .build();
    }

    private static MessageEntity vocal() {
        return MessageEntity.builder()
            .id(MESSAGE).conversationId(CONVERSATION).auteurId(PRESTATAIRE).type(TypeMessage.AUDIO)
            .cleAudio("6f1c2b0e-0000-4000-8000-000000000001").formatAudio(FormatAudio.M4A).dureeAudioMs(3500)
            .lu(false).createdAt(T.plusMinutes(1))
            .build();
    }
}
