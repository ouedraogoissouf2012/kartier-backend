package com.kartier.integration;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.kartier.application.fake.MessagesVocaux;
import com.kartier.application.port.in.EnvoyerMessageVocalUseCase;
import com.kartier.application.port.out.GenerateTokenPort;
import com.kartier.domain.model.User;
import com.kartier.domain.model.UserRole;
import com.kartier.support.AvecPostgresReel;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.Base64;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Parcours des messages vocaux (#12) sur l'application complète : vrais jetons JWT, filtres et règles de sécurité,
 * contrôleurs, use cases, PostgreSQL migré par Flyway (V17 comprise) et fichiers écrits chiffrés dans un répertoire
 * temporaire propre à ce test. On y vérifie ce qu'aucun test isolé ne voit : la ligne {@code messages} porte la clé
 * du seul fichier écrit, la date de la réponse est celle de la base, aucun fichier ne reste quand l'envoi est refusé
 * ou que l'enregistrement du message échoue, et les messages texte gardent leur forme.
 */
@SpringBootTest
@AutoConfigureMockMvc
class MessagesVocauxParcoursIT extends AvecPostgresReel {

    private static final Path REPERTOIRE_KYC = repertoireTemporaire();
    private static final Path REPERTOIRE_AUDIO = REPERTOIRE_KYC.resolve("messages-vocaux");

    @DynamicPropertySource
    static void configuration(DynamicPropertyRegistry proprietes) {
        proprietes.add("kartier.jwt.secret", () -> base64Aleatoire(48));
        proprietes.add("kartier.kyc.repertoire", REPERTOIRE_KYC::toString);
        proprietes.add("kartier.kyc.cle-chiffrement", () -> base64Aleatoire(32));
    }

    @AfterAll
    static void nettoyer() throws IOException {
        try (Stream<Path> chemins = Files.walk(REPERTOIRE_KYC.getParent())) {
            chemins.sorted(Comparator.reverseOrder()).forEach(chemin -> chemin.toFile().delete());
        }
    }

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private GenerateTokenPort jetons;

    @Autowired
    private EnvoyerMessageVocalUseCase envoyerMessageVocal;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private ObjectMapper json;

    private Acteur client;
    private Acteur prestataire;
    private Acteur tiers;
    private UUID conversation;

    @BeforeEach
    void donnees() throws Exception {
        client = acteur(UserRole.CLIENT);
        prestataire = acteur(UserRole.PRESTATAIRE);
        tiers = acteur(UserRole.CLIENT);
        String reponse = mvc.perform(post("/api/v1/chat/conversations").param("prestataireId", prestataire.id().toString())
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + client.jeton()))
            .andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString();
        conversation = UUID.fromString(json.readTree(reponse).get("id").asText());
    }

    @Test
    @DisplayName("refus, trois formats envoyés, écoute par l'autre participant (plages comprises), tiers refusé, textes inchangés")
    void parcoursComplet() throws Exception {
        Set<Path> avant = fichiers();

        envoyer(tiers, "voix.ogg", MessagesVocaux.oggOpus(Duration.ofSeconds(2))).andExpect(status().isForbidden());
        envoyer(client, "voix.ogg", MessagesVocaux.executable()).andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.message").value("Format non accepté : le message vocal doit être un fichier M4A (AAC), Ogg (Opus) ou MP3"));
        envoyer(client, "voix.ogg", MessagesVocaux.oggOpus(Duration.ofSeconds(61))).andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.message").value("Le message vocal dépasse 60 secondes (durée mesurée : 61,0 s)"));
        envoyer(client, "voix.ogg", new byte[0]).andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.message").value("Le message vocal est vide"));
        envoyer(client, "voix.mp3", new byte[2 * 1024 * 1024 + 1]).andExpect(status().isPayloadTooLarge());
        assertThat(fichiers()).as("aucun fichier écrit pour un envoi refusé").isEqualTo(avant);
        assertThat(messagesVocaux()).isZero();

        byte[] ogg = MessagesVocaux.oggOpus(Duration.ofMillis(12_340));
        JsonNode envoye = lire(envoyer(client, "../../evade.png", ogg, "dureeMs", "1000")
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.type").value("AUDIO"))
            .andExpect(jsonPath("$.contenu").value("Message vocal (0:12)"))
            .andExpect(jsonPath("$.auteurId").value(client.id().toString()))
            .andExpect(jsonPath("$.audio.dureeMs").value(12_340))
            .andExpect(jsonPath("$.audio.format").value("OGG"))
            .andExpect(jsonPath("$.audio.typeMime").value("audio/ogg")));
        UUID vocal = UUID.fromString(envoye.get("id").asText());
        assertThat(envoye.get("audio").get("url").asText()).isEqualTo("/api/v1/messages/audio/" + vocal);

        Map<String, Object> ligne = jdbc.queryForMap(
            "SELECT type, contenu, cle_audio, format_audio, duree_audio_ms, created_at FROM messages WHERE id = ?", vocal);
        String cle = (String) ligne.get("cle_audio");
        assertThat(ligne).containsEntry("type", "AUDIO").containsEntry("format_audio", "OGG").containsEntry("duree_audio_ms", 12_340);
        assertThat(ligne.get("contenu")).isNull();
        assertThat(UUID.fromString(cle).toString()).isEqualTo(cle);
        assertThat(envoye.toString()).as("la clé ne sort jamais").doesNotContain(cle);
        assertThat(((Timestamp) ligne.get("created_at")).toLocalDateTime())
            .as("la date de la réponse est celle de la base").isEqualTo(LocalDateTime.parse(envoye.get("createdAt").asText()));
        assertThat(nouveauxFichiers(avant)).containsExactly(REPERTOIRE_AUDIO.resolve(cle));
        assertThat(contient(Files.readAllBytes(REPERTOIRE_AUDIO.resolve(cle)), "OggS".getBytes())).as("en clair sur le disque").isFalse();
        assertThat(Files.exists(REPERTOIRE_KYC.getParent().resolve("evade.png"))).isFalse();

        envoyer(prestataire, "voix.m4a", MessagesVocaux.m4a(Duration.ofMillis(59_000))).andExpect(status().isCreated())
            .andExpect(jsonPath("$.audio.format").value("M4A")).andExpect(jsonPath("$.audio.dureeMs").value(59_000));
        envoyer(prestataire, "voix.mp3", MessagesVocaux.mp3(Duration.ofMillis(4_800))).andExpect(status().isCreated())
            .andExpect(jsonPath("$.audio.format").value("MP3")).andExpect(jsonPath("$.audio.dureeMs").value(4_800));
        assertThat(nouveauxFichiers(avant)).hasSize(3);

        ecouter(prestataire, vocal).andExpect(status().isOk())
            .andExpect(content().contentType("audio/ogg"))
            .andExpect(content().bytes(ogg))
            .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
            .andExpect(header().string("X-Content-Type-Options", "nosniff"));
        ecouter(client, vocal).andExpect(status().isOk()).andExpect(content().bytes(ogg));
        mvc.perform(get("/api/v1/messages/audio/{id}", vocal).header(HttpHeaders.AUTHORIZATION, "Bearer " + prestataire.jeton())
                .header(HttpHeaders.RANGE, "bytes=0-3"))
            .andExpect(status().isPartialContent())
            .andExpect(header().string(HttpHeaders.CONTENT_RANGE, "bytes 0-3/" + ogg.length))
            .andExpect(content().bytes("OggS".getBytes()));
        ecouter(tiers, vocal).andExpect(status().isForbidden()).andExpect(jsonPath("$.message").value("Message inaccessible"));
        ecouter(client, UUID.randomUUID()).andExpect(status().isForbidden()).andExpect(jsonPath("$.message").value("Message inaccessible"));
        mvc.perform(get("/api/v1/messages/audio/{id}", vocal)).andExpect(status().isForbidden());

        JsonNode texte = lire(mvc.perform(post("/api/v1/chat/messages").contentType(MediaType.APPLICATION_JSON)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + client.jeton())
                .content("{\"conversationId\":\"" + conversation + "\",\"contenu\":\"Et voici le texte\"}"))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.type").value("TEXT"))
            .andExpect(jsonPath("$.contenu").value("Et voici le texte"))
            .andExpect(jsonPath("$.audio").value(nullValue())));
        UUID idTexte = UUID.fromString(texte.get("id").asText());
        assertThat(jdbc.queryForObject("SELECT created_at FROM messages WHERE id = ?", Timestamp.class, idTexte).toLocalDateTime())
            .as("un texte aussi porte sa date dès la réponse").isEqualTo(LocalDateTime.parse(texte.get("createdAt").asText()));
        ecouter(client, idTexte).andExpect(status().isNotFound());
        ecouter(tiers, idTexte).andExpect(status().isForbidden());

        mvc.perform(get("/api/v1/chat/conversations/{id}/messages", conversation)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + prestataire.jeton()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.length()").value(4))
            .andExpect(jsonPath("$[0].type").value("AUDIO"))
            .andExpect(jsonPath("$[0].contenu").value("Message vocal (0:12)"))
            .andExpect(jsonPath("$[0].audio.url").value("/api/v1/messages/audio/" + vocal))
            .andExpect(jsonPath("$[1].audio.format").value("M4A"))
            .andExpect(jsonPath("$[2].audio.format").value("MP3"))
            .andExpect(jsonPath("$[3].type").value("TEXT"))
            .andExpect(jsonPath("$[3].contenu").value("Et voici le texte"))
            .andExpect(jsonPath("$[3].audio").value(nullValue()));
    }

    @Test
    @DisplayName("l'enregistrement du message échoue en base (après l'écriture du fichier) : 500, aucun fichier ne reste, aucun message")
    void enregistrementEnEchec() throws Exception {
        Set<Path> avant = fichiers();
        String fonction = "refuser_message_" + client.id().toString().replace("-", "");
        jdbc.execute("CREATE FUNCTION " + fonction + "() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN "
            + "IF NEW.auteur_id = '" + client.id() + "' THEN RAISE EXCEPTION 'insertion refusée pour le test'; END IF; "
            + "RETURN NEW; END $$");
        jdbc.execute("CREATE TRIGGER " + fonction + " BEFORE INSERT ON messages FOR EACH ROW EXECUTE FUNCTION " + fonction + "()");
        try {
            envoyer(client, "voix.ogg", MessagesVocaux.oggOpus(Duration.ofSeconds(3))).andExpect(status().isInternalServerError());
        } finally {
            jdbc.execute("DROP TRIGGER " + fonction + " ON messages");
            jdbc.execute("DROP FUNCTION " + fonction + "()");
        }

        assertThat(nouveauxFichiers(avant)).as("fichier écrit puis effacé à l'annulation").isEmpty();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM messages WHERE auteur_id = ?", Integer.class, client.id())).isZero();
    }

    @Test
    @DisplayName("transaction annulée après l'écriture du fichier : le fichier est supprimé, aucun message n'est créé")
    void transactionAnnulee() {
        Set<Path> avant = fichiers();

        new TransactionTemplate(transactionManager).executeWithoutResult(statut -> {
            envoyerMessageVocal.execute(new EnvoyerMessageVocalUseCase.Command(conversation, client.id(),
                MessagesVocaux.mp3(Duration.ofMillis(240))));
            assertThat(nouveauxFichiers(avant)).as("écrit pendant la transaction").hasSize(1);
            statut.setRollbackOnly();
        });

        assertThat(nouveauxFichiers(avant)).isEmpty();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM messages WHERE auteur_id = ?", Integer.class, client.id())).isZero();
    }

    private ResultActions envoyer(Acteur auteur, String nomDeFichier, byte[] contenu, String... champsEnPlus) throws Exception {
        var requete = multipart("/api/v1/messages/audio")
            .file(new MockMultipartFile("audio", nomDeFichier, MediaType.IMAGE_PNG_VALUE, contenu))
            .param("conversationId", conversation.toString())
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + auteur.jeton());
        for (int i = 0; i + 1 < champsEnPlus.length; i += 2) {
            requete.param(champsEnPlus[i], champsEnPlus[i + 1]);
        }
        return mvc.perform(requete);
    }

    private ResultActions ecouter(Acteur lecteur, UUID message) throws Exception {
        return mvc.perform(get("/api/v1/messages/audio/{id}", message).header(HttpHeaders.AUTHORIZATION, "Bearer " + lecteur.jeton()));
    }

    private JsonNode lire(ResultActions resultat) throws Exception {
        return json.readTree(resultat.andReturn().getResponse().getContentAsString());
    }

    private int messagesVocaux() {
        return jdbc.queryForObject("SELECT count(*) FROM messages WHERE conversation_id = ? AND type = 'AUDIO'", Integer.class, conversation);
    }

    private Acteur acteur(UserRole role) {
        UUID id = UUID.randomUUID();
        String email = id + "@example.test";
        jdbc.update("INSERT INTO users (id, nom, email, password, role) VALUES (?, ?, ?, ?, ?)",
            id, "Utilisateur " + role, email, "!aucune-connexion", role.name());
        String jeton = jetons.generateToken(User.builder().id(id).email(email).role(role).build());
        return new Acteur(id, jeton);
    }

    private static Set<Path> fichiers() {
        if (!Files.exists(REPERTOIRE_AUDIO)) {
            return Set.of();
        }
        try (Stream<Path> contenu = Files.list(REPERTOIRE_AUDIO)) {
            return contenu.collect(Collectors.toSet());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static List<Path> nouveauxFichiers(Set<Path> avant) {
        return fichiers().stream().filter(f -> !avant.contains(f)).sorted().toList();
    }

    private static boolean contient(byte[] botte, byte[] aiguille) {
        for (int i = 0; i + aiguille.length <= botte.length; i++) {
            if (Arrays.equals(botte, i, i + aiguille.length, aiguille, 0, aiguille.length)) {
                return true;
            }
        }
        return false;
    }

    private static Path repertoireTemporaire() {
        try {
            return Files.createDirectories(Files.createTempDirectory("kartier-audio-it-").resolve("coffre"));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static String base64Aleatoire(int octets) {
        byte[] valeur = new byte[octets];
        new SecureRandom().nextBytes(valeur);
        return Base64.getEncoder().encodeToString(valeur);
    }

    private record Acteur(UUID id, String jeton) {
    }
}
