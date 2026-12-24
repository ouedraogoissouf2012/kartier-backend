package com.kartier.application.service;

import com.kartier.application.fake.InMemoryConversationStore;
import com.kartier.application.fake.InMemoryUserStore;
import com.kartier.application.fake.Utilisateurs;
import com.kartier.application.port.in.GetOrCreateConversationUseCase.Command;
import com.kartier.domain.model.Conversation;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Non figés volontairement : le contrôle que le destinataire est bien un prestataire et que
 * l'appelant a le droit d'ouvrir la conversation (#22).
 */
class GetOrCreateConversationServiceTest {

    private static final UUID CLIENT = UUID.randomUUID();
    private static final UUID PRESTATAIRE = UUID.randomUUID();
    private static final UUID DEMANDE = UUID.randomUUID();

    private InMemoryConversationStore conversations;
    private InMemoryUserStore users;
    private GetOrCreateConversationService service;

    @BeforeEach
    void setUp() {
        conversations = new InMemoryConversationStore();
        users = new InMemoryUserStore();
        service = new GetOrCreateConversationService(conversations, users);
    }

    @Test
    @DisplayName("une conversation existe déjà pour ce client, ce prestataire et cette demande : elle est reprise")
    void repriseDeLaConversationExistante() {
        Conversation existante = conversation(DEMANDE);
        conversations.existe(existante);

        Conversation resultat = service.execute(new Command(CLIENT, PRESTATAIRE, DEMANDE));

        assertThat(resultat).isSameAs(existante);
        assertThat(conversations.creees()).isEmpty();
    }

    @Test
    @DisplayName("sans demande précisée, la conversation existante entre les deux participants est reprise")
    void repriseSansDemandePrecisee() {
        Conversation existante = conversation(DEMANDE);
        conversations.existe(existante);

        assertThat(service.execute(new Command(CLIENT, PRESTATAIRE, null))).isSameAs(existante);
        assertThat(conversations.creees()).isEmpty();
    }

    @Test
    @DisplayName("aucune conversation : elle est créée avec les noms des deux participants et la demande")
    void creationAvecLesNoms() {
        users.existe(Utilisateurs.client(CLIENT));
        users.existe(Utilisateurs.prestataire(PRESTATAIRE));

        Conversation creee = service.execute(new Command(CLIENT, PRESTATAIRE, DEMANDE));

        assertThat(conversations.creees()).singleElement().isSameAs(creee);
        assertThat(creee.getId()).isNotNull();
        assertThat(creee.getClientId()).isEqualTo(CLIENT);
        assertThat(creee.getClientNom()).isEqualTo("Awa Cliente");
        assertThat(creee.getPrestataireId()).isEqualTo(PRESTATAIRE);
        assertThat(creee.getPrestataireNom()).isEqualTo("Yao Prestataire");
        assertThat(creee.getDemandeId()).isEqualTo(DEMANDE);
    }

    @Test
    @DisplayName("une conversation sur une autre demande ne compte pas : une nouvelle est créée")
    void autreDemandeAutreConversation() {
        conversations.existe(conversation(UUID.randomUUID()));

        Conversation creee = service.execute(new Command(CLIENT, PRESTATAIRE, DEMANDE));

        assertThat(conversations.creees()).singleElement().isSameAs(creee);
        assertThat(creee.getDemandeId()).isEqualTo(DEMANDE);
    }

    @Test
    @DisplayName("participant introuvable : nommé « Inconnu »")
    void participantInconnu() {
        Conversation creee = service.execute(new Command(CLIENT, PRESTATAIRE, null));

        assertThat(creee.getClientNom()).isEqualTo("Inconnu");
        assertThat(creee.getPrestataireNom()).isEqualTo("Inconnu");
    }

    private static Conversation conversation(UUID demande) {
        return Conversation.builder()
            .id(UUID.randomUUID())
            .clientId(CLIENT)
            .prestataireId(PRESTATAIRE)
            .demandeId(demande)
            .createdAt(LocalDateTime.of(2026, 3, 1, 9, 0))
            .build();
    }
}
