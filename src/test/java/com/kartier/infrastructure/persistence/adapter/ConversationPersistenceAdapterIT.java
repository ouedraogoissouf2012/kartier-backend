package com.kartier.infrastructure.persistence.adapter;

import com.kartier.domain.model.Conversation;
import com.kartier.domain.model.Message;
import com.kartier.domain.model.audio.FormatAudio;
import com.kartier.domain.model.audio.ReferenceAudio;
import com.kartier.support.AvecPostgresReel;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Lectures des conversations et des messages sur PostgreSQL réel (#31) : chacune rend les noms des participants (ou de
 * l'auteur) dans la <b>même instruction SQL</b>, quel que soit le nombre de conversations, de messages ou
 * d'interlocuteurs. Avant #31, chaque conversation lue déclenchait une lecture par participant, et chaque message une
 * lecture de son auteur.
 *
 * <p>Le nombre d'instructions est celui que Hibernate prépare ({@link Statistics#getPrepareStatementCount()}), dans une
 * transaction en lecture seule comme celle d'un use case. Chaque interlocuteur est distinct : le cache de premier niveau
 * ne masque rien.
 */
@DataJpaTest(properties = {
    "spring.jpa.properties.hibernate.generate_statistics=true",
    "logging.level.org.hibernate.engine.internal.StatisticalLoggingSessionEventListener=WARN"
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(ConversationPersistenceAdapter.class)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class ConversationPersistenceAdapterIT extends AvecPostgresReel {

    private static final LocalDateTime T = LocalDateTime.of(2026, 11, 3, 14, 0, 0, 654_321_000);

    @Autowired
    private ConversationPersistenceAdapter conversations;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private EntityManagerFactory entityManagerFactory;

    private TransactionTemplate lectureSeule;

    @BeforeEach
    void transaction() {
        lectureSeule = new TransactionTemplate(transactionManager);
        lectureSeule.setReadOnly(true);
    }

    @Test
    @DisplayName("conversations d'un client : une instruction, avec 1 comme avec 4 ; noms des deux participants, la plus récente d'abord")
    void conversationsDUnClient() {
        Compte client = compte("CLIENT", "Awa Kouassi");
        List<Conversation> attendues = new ArrayList<>();
        attendues.add(0, conversation(client, compte("PRESTATAIRE", "Yao Plombier"), null, 1));

        Mesure<List<Conversation>> une = mesurer(() -> conversations.findByUserId(client.id()));

        attendues.add(0, conversation(client, compte("PRESTATAIRE", "Koffi Électricien"), null, 2));
        attendues.add(0, conversation(client, compte("PRESTATAIRE", "Adjoua Jardinière"), demande(client), 3));
        attendues.add(0, conversation(client, compte("PRESTATAIRE", "Bamba Peintre"), null, 4));
        Mesure<List<Conversation>> quatre = mesurer(() -> conversations.findByUserId(client.id()));

        assertThat(une.instructions()).isEqualTo(1);
        assertThat(quatre.instructions()).as("une seule instruction pour 4 conversations et 4 prestataires").isEqualTo(1);
        assertThat(quatre.resultat()).usingRecursiveFieldByFieldElementComparator().containsExactlyElementsOf(attendues);
    }

    @Test
    @DisplayName("conversations d'un prestataire : une instruction ; nom de chaque client")
    void conversationsDUnPrestataire() {
        Compte prestataire = compte("PRESTATAIRE", "Yao Plombier");
        List<Conversation> attendues = new ArrayList<>();
        attendues.add(0, conversation(compte("CLIENT", "Awa Kouassi"), prestataire, null, 1));
        attendues.add(0, conversation(compte("CLIENT", "Moussa Traoré"), prestataire, null, 2));
        attendues.add(0, conversation(compte("CLIENT", "Fanta Diabaté"), prestataire, null, 3));

        Mesure<List<Conversation>> lues = mesurer(() -> conversations.findByUserId(prestataire.id()));

        assertThat(lues.instructions()).isEqualTo(1);
        assertThat(lues.resultat()).usingRecursiveFieldByFieldElementComparator().containsExactlyElementsOf(attendues);
    }

    @Test
    @DisplayName("une conversation par identifiant : une instruction, les deux noms ; inconnue : vide, une instruction")
    void parIdentifiant() {
        Compte client = compte("CLIENT", "Awa Kouassi");
        Conversation attendue = conversation(client, compte("PRESTATAIRE", "Yao Plombier"), demande(client), 1);

        Mesure<Optional<Conversation>> lue = mesurer(() -> conversations.findById(attendue.getId()));
        Mesure<Optional<Conversation>> inconnue = mesurer(() -> conversations.findById(UUID.randomUUID()));

        assertThat(lue.instructions()).isEqualTo(1);
        assertThat(lue.resultat()).get().usingRecursiveComparison().isEqualTo(attendue);
        assertThat(inconnue.instructions()).isEqualTo(1);
        assertThat(inconnue.resultat()).isEmpty();
    }

    @Test
    @DisplayName("conversation existante d'un client et d'un prestataire pour une demande : une instruction, les deux noms")
    void existantePourUneDemande() {
        Compte client = compte("CLIENT", "Awa Kouassi");
        Compte prestataire = compte("PRESTATAIRE", "Yao Plombier");
        UUID demande = demande(client);
        Conversation attendue = conversation(client, prestataire, demande, 1);
        conversation(client, prestataire, demande(client), 2);

        Mesure<Optional<Conversation>> lue =
            mesurer(() -> conversations.findByClientAndPrestataire(client.id(), prestataire.id(), demande));

        assertThat(lue.instructions()).isEqualTo(1);
        assertThat(lue.resultat()).get().usingRecursiveComparison().isEqualTo(attendue);
    }

    @Test
    @DisplayName("messages d'une conversation : une instruction, avec 2 comme avec 6 ; nom de l'auteur de chacun, le plus ancien d'abord")
    void messages() {
        Compte client = compte("CLIENT", "Awa Kouassi");
        Compte prestataire = compte("PRESTATAIRE", "Yao Plombier");
        UUID conversation = conversation(client, prestataire, null, 1).getId();
        List<Message> attendus = new ArrayList<>();
        attendus.add(texte(conversation, client, 1));
        attendus.add(vocal(conversation, prestataire, 2));

        Mesure<List<Message>> deux = mesurer(() -> conversations.findMessages(conversation, 0, 50));

        for (int rang = 3; rang <= 6; rang++) {
            attendus.add(texte(conversation, rang % 2 == 1 ? client : prestataire, rang));
        }
        Mesure<List<Message>> six = mesurer(() -> conversations.findMessages(conversation, 0, 50));
        Mesure<List<Message>> page = mesurer(() -> conversations.findMessages(conversation, 1, 4));

        assertThat(deux.instructions()).isEqualTo(1);
        assertThat(six.instructions()).as("une seule instruction pour 6 messages").isEqualTo(1);
        assertThat(six.resultat()).usingRecursiveFieldByFieldElementComparator().containsExactlyElementsOf(attendus);
        assertThat(page.resultat()).usingRecursiveFieldByFieldElementComparator()
            .as("seconde page de 4 : les 5e et 6e messages").containsExactlyElementsOf(attendus.subList(4, 6));
    }

    @Test
    @DisplayName("un message par identifiant : une instruction, le nom de son auteur ; vocal relu avec sa référence audio")
    void messageParIdentifiant() {
        Compte client = compte("CLIENT", "Awa Kouassi");
        Compte prestataire = compte("PRESTATAIRE", "Yao Plombier");
        UUID conversation = conversation(client, prestataire, null, 1).getId();
        Message attendu = vocal(conversation, prestataire, 1);

        Mesure<Optional<Message>> lu = mesurer(() -> conversations.findMessageById(attendu.getId()));
        Mesure<Optional<Message>> inconnu = mesurer(() -> conversations.findMessageById(UUID.randomUUID()));

        assertThat(lu.instructions()).isEqualTo(1);
        assertThat(lu.resultat()).get().usingRecursiveComparison().isEqualTo(attendu);
        assertThat(inconnu.instructions()).isEqualTo(1);
        assertThat(inconnu.resultat()).isEmpty();
    }

    private <T> Mesure<T> mesurer(Supplier<T> lecture) {
        Statistics statistiques = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        statistiques.clear();
        T resultat = lectureSeule.execute(statut -> lecture.get());
        return new Mesure<>(resultat, statistiques.getPrepareStatementCount());
    }

    private Compte compte(String role, String nom) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO users (id, nom, email, password, role) VALUES (?, ?, ?, 'x', ?)",
            id, nom, id + "@example.test", role);
        return new Compte(id, nom);
    }

    private UUID demande(Compte client) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO demandes (id, client_id, categorie, titre, statut) VALUES (?, ?, 'PLOMBERIE', 'Fuite', 'OUVERTE')",
            id, client.id());
        return id;
    }

    /** Conversation insérée en JDBC, ouverte {@code rang} heures après T. */
    private Conversation conversation(Compte client, Compte prestataire, UUID demande, int rang) {
        UUID id = UUID.randomUUID();
        LocalDateTime ouverte = T.plusHours(rang);
        jdbc.update("INSERT INTO conversations (id, demande_id, client_id, prestataire_id, created_at) VALUES (?, ?, ?, ?, ?)",
            id, demande, client.id(), prestataire.id(), Timestamp.valueOf(ouverte));
        return Conversation.builder()
            .id(id).demandeId(demande)
            .clientId(client.id()).clientNom(client.nom())
            .prestataireId(prestataire.id()).prestataireNom(prestataire.nom())
            .createdAt(ouverte)
            .build();
    }

    /** Message texte envoyé {@code rang} minutes après T. */
    private Message texte(UUID conversation, Compte auteur, int rang) {
        UUID id = UUID.randomUUID();
        LocalDateTime envoye = T.plusMinutes(rang);
        jdbc.update("""
            INSERT INTO messages (id, conversation_id, auteur_id, type, contenu, lu, created_at)
            VALUES (?, ?, ?, 'TEXT', ?, ?, ?)""",
            id, conversation, auteur.id(), "Message " + rang, rang % 2 == 0, Timestamp.valueOf(envoye));
        return Message.builder()
            .id(id).conversationId(conversation).auteurId(auteur.id()).auteurNom(auteur.nom())
            .contenu("Message " + rang).lu(rang % 2 == 0).createdAt(envoye)
            .build();
    }

    /** Message vocal envoyé {@code rang} minutes après T. */
    private Message vocal(UUID conversation, Compte auteur, int rang) {
        UUID id = UUID.randomUUID();
        String cle = UUID.randomUUID().toString();
        LocalDateTime envoye = T.plusMinutes(rang);
        jdbc.update("""
            INSERT INTO messages (id, conversation_id, auteur_id, type, cle_audio, format_audio, duree_audio_ms, lu, created_at)
            VALUES (?, ?, ?, 'AUDIO', ?, 'OGG', 4200, false, ?)""",
            id, conversation, auteur.id(), cle, Timestamp.valueOf(envoye));
        return Message.builder()
            .id(id).conversationId(conversation).auteurId(auteur.id()).auteurNom(auteur.nom())
            .audio(new ReferenceAudio(cle, FormatAudio.OGG, Duration.ofMillis(4200))).lu(false).createdAt(envoye)
            .build();
    }

    private record Compte(UUID id, String nom) {
    }

    private record Mesure<T>(T resultat, long instructions) {
    }
}
