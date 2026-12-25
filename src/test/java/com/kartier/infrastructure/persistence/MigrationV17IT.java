package com.kartier.infrastructure.persistence;

import com.kartier.support.AvecPostgresReel;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.jdbc.JdbcTest;
import org.springframework.core.env.Environment;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * V17 (#12) appliquée à une base qui contient déjà des messages : base neuve créée dans le conteneur de test, migrée
 * jusqu'à V15, peuplée comme le permettait l'ancien schéma, puis migrée jusqu'à V17. Vérifie que les messages
 * existants deviennent des textes intacts, et que les contraintes empêchent tout message incohérent (vocal sans
 * fichier, texte avec fichier, clé qui ne serait pas celle du stockage…).
 */
@JdbcTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class MigrationV17IT extends AvecPostgresReel {

    private static final String CLE = "3f1c2b8e-6d4a-4c1e-9b7f-0a1b2c3d4e5f";

    @Autowired
    private JdbcTemplate conteneur;

    @Autowired
    private Environment environnement;

    private String base;
    private JdbcTemplate jdbc;
    private DriverManagerDataSource source;

    @BeforeEach
    void baseNeuve() {
        base = "migration_v17_" + UUID.randomUUID().toString().replace("-", "");
        conteneur.execute("CREATE DATABASE " + base);
        String url = environnement.getRequiredProperty("spring.datasource.url");
        source = new DriverManagerDataSource(url.substring(0, url.lastIndexOf('/') + 1) + base,
            environnement.getRequiredProperty("spring.datasource.username"),
            environnement.getRequiredProperty("spring.datasource.password"));
        jdbc = new JdbcTemplate(source);
    }

    @AfterEach
    void supprimerLaBase() {
        conteneur.execute("DROP DATABASE IF EXISTS " + base + " WITH (FORCE)");
    }

    @Test
    @DisplayName("messages existants : tous TEXT, contenu intact, aucune colonne audio remplie")
    void messagesExistants() {
        migrerJusquA("15");
        UUID conversation = conversation();
        UUID premier = messageAncien(conversation, "Bonjour, êtes-vous disponible ?");
        UUID second = messageAncien(conversation, "Oui, demain matin");

        migrerJusquA("17");

        Map<String, Object> ligne = jdbc.queryForMap(
            "SELECT type, contenu, cle_audio, format_audio, duree_audio_ms FROM messages WHERE id = ?", premier);
        assertThat(ligne).containsEntry("type", "TEXT").containsEntry("contenu", "Bonjour, êtes-vous disponible ?");
        assertThat(ligne.get("cle_audio")).isNull();
        assertThat(ligne.get("format_audio")).isNull();
        assertThat(ligne.get("duree_audio_ms")).isNull();
        assertThat(jdbc.queryForObject("SELECT type FROM messages WHERE id = ?", String.class, second)).isEqualTo("TEXT");
    }

    @Test
    @DisplayName("insertion sans type (instance de l'ancienne version pendant un déploiement) : un texte")
    void insertionSansType() {
        migrerJusquA("17");

        UUID message = messageAncien(conversation(), "Message d'une instance non encore remplacée");

        assertThat(jdbc.queryForObject("SELECT type FROM messages WHERE id = ?", String.class, message)).isEqualTo("TEXT");
    }

    @Test
    @DisplayName("message vocal complet : accepté")
    void vocalComplet() {
        migrerJusquA("17");

        vocal(conversation(), CLE, "OGG", 12_340);

        assertThat(jdbc.queryForObject("SELECT count(*) FROM messages WHERE type = 'AUDIO'", Integer.class)).isEqualTo(1);
    }

    @Test
    @DisplayName("après V17 : chaque incohérence est refusée par sa contrainte")
    void contraintes() {
        migrerJusquA("17");
        UUID conversation = conversation();
        UUID auteur = auteurDe(conversation);

        assertThatThrownBy(() -> inserer(conversation, auteur, "AUDIO", null, null, "OGG", 1_000))
            .as("vocal sans fichier").isInstanceOf(DataIntegrityViolationException.class).hasMessageContaining("ck_messages_audio");
        assertThatThrownBy(() -> inserer(conversation, auteur, "AUDIO", null, CLE, null, 1_000))
            .as("vocal sans format").isInstanceOf(DataIntegrityViolationException.class).hasMessageContaining("ck_messages_audio");
        assertThatThrownBy(() -> inserer(conversation, auteur, "AUDIO", null, CLE, "OGG", null))
            .as("vocal sans durée").isInstanceOf(DataIntegrityViolationException.class).hasMessageContaining("ck_messages_audio");
        assertThatThrownBy(() -> inserer(conversation, auteur, "AUDIO", "légende", CLE, "OGG", 1_000))
            .as("vocal avec texte").isInstanceOf(DataIntegrityViolationException.class).hasMessageContaining("ck_messages_texte");
        assertThatThrownBy(() -> inserer(conversation, auteur, "TEXT", null, null, null, null))
            .as("texte sans contenu").isInstanceOf(DataIntegrityViolationException.class).hasMessageContaining("ck_messages_texte");
        assertThatThrownBy(() -> inserer(conversation, auteur, "TEXT", "Bonjour", CLE, "OGG", 1_000))
            .as("texte avec fichier").isInstanceOf(DataIntegrityViolationException.class).hasMessageContaining("ck_messages_audio");
        assertThatThrownBy(() -> inserer(conversation, auteur, "VIDEO", null, null, null, null))
            .as("type inconnu").isInstanceOf(DataIntegrityViolationException.class).hasMessageContaining("ck_messages_type");
        assertThatThrownBy(() -> inserer(conversation, auteur, "AUDIO", null, CLE, "WAV", 1_000))
            .as("format inconnu").isInstanceOf(DataIntegrityViolationException.class).hasMessageContaining("ck_messages_format_audio");
        assertThatThrownBy(() -> inserer(conversation, auteur, "AUDIO", null, CLE, "OGG", 0))
            .as("durée nulle").isInstanceOf(DataIntegrityViolationException.class).hasMessageContaining("ck_messages_duree_audio");
        assertThatThrownBy(() -> inserer(conversation, auteur, "AUDIO", null, "../../etc/passwd", "OGG", 1_000))
            .as("clé hors de la forme du stockage").isInstanceOf(DataIntegrityViolationException.class).hasMessageContaining("ck_messages_cle_audio");
        assertThatThrownBy(() -> inserer(conversation, auteur, "AUDIO", null, CLE.toUpperCase(), "OGG", 1_000))
            .as("clé en majuscules").isInstanceOf(DataIntegrityViolationException.class).hasMessageContaining("ck_messages_cle_audio");

        vocal(conversation, CLE, "MP3", 1_000);
        assertThatThrownBy(() -> vocal(conversation, CLE, "MP3", 2_000))
            .as("un fichier pour deux messages").isInstanceOf(DataIntegrityViolationException.class).hasMessageContaining("uq_messages_cle_audio");
    }

    private void migrerJusquA(String version) {
        Flyway.configure().dataSource(source).locations("classpath:db/migration").target(version).load().migrate();
    }

    private UUID conversation() {
        UUID client = utilisateur("CLIENT");
        UUID prestataire = utilisateur("PRESTATAIRE");
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO conversations (id, client_id, prestataire_id) VALUES (?, ?, ?)", id, client, prestataire);
        return id;
    }

    private UUID auteurDe(UUID conversation) {
        return jdbc.queryForObject("SELECT client_id FROM conversations WHERE id = ?", UUID.class, conversation);
    }

    /** Message dans le schéma d'avant V17 : ni type ni colonne audio. */
    private UUID messageAncien(UUID conversation, String contenu) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO messages (id, conversation_id, auteur_id, contenu) VALUES (?, ?, ?, ?)",
            id, conversation, auteurDe(conversation), contenu);
        return id;
    }

    private void vocal(UUID conversation, String cle, String format, int dureeMs) {
        inserer(conversation, auteurDe(conversation), "AUDIO", null, cle, format, dureeMs);
    }

    private void inserer(UUID conversation, UUID auteur, String type, String contenu, String cle, String format, Integer dureeMs) {
        jdbc.update("INSERT INTO messages (conversation_id, auteur_id, type, contenu, cle_audio, format_audio, duree_audio_ms) "
            + "VALUES (?, ?, ?, ?, ?, ?, ?)", conversation, auteur, type, contenu, cle, format, dureeMs);
    }

    private UUID utilisateur(String role) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO users (id, nom, email, password, role) VALUES (?, ?, ?, ?, ?)",
            id, "Utilisateur " + role, id + "@example.test", "!aucune-connexion", role);
        return id;
    }
}
