package com.kartier.infrastructure.persistence;

import com.kartier.support.AvecPostgresReel;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.jdbc.JdbcTest;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.sql.ResultSet;
import java.sql.Statement;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * V26 (#32, ADR 0013) : index (propriétaire, date, identifiant) des listes lues par pages. Chaque index a la définition
 * attendue ; les deux index qu'ils prolongent ont disparu, ceux des autres lectures restent ; et la requête de page
 * suivante, avec sa borne redondante, commence bien sa lecture d'index à la position (condition d'index, pas un filtre).
 * Le plan est demandé parcours séquentiel interdit : sur les petites tables des tests, PostgreSQL préférerait les lire en
 * entier, ce qui ne dirait rien de l'index. La requête lit la ligne entière, comme celle de l'application.
 */
@JdbcTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class MigrationV26IT extends AvecPostgresReel {

    @Autowired
    private JdbcTemplate base;

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', quoteCharacter = '"', value = {
        "idx_messages_conversation_chrono|CREATE INDEX idx_messages_conversation_chrono ON public.messages USING btree (conversation_id, created_at DESC, id DESC)",
        "idx_notifications_destinataire_chrono|CREATE INDEX idx_notifications_destinataire_chrono ON public.notifications USING btree (user_id, created_at DESC, id DESC)",
        "idx_users_inscription|CREATE INDEX idx_users_inscription ON public.users USING btree (created_at DESC, id DESC)"
    })
    @DisplayName("index créés, avec leur définition exacte")
    void indexCrees(String nom, String definition) {
        assertThat(base.queryForList("SELECT indexdef FROM pg_indexes WHERE indexname = ?", String.class, nom))
            .containsExactly(definition);
    }

    @Test
    @DisplayName("index remplacés (préfixes des nouveaux) supprimés ; index des autres lectures gardés")
    void indexRemplacesEtGardes() {
        List<String> presents = base.queryForList(
            "SELECT indexname FROM pg_indexes WHERE tablename IN ('messages', 'notifications', 'users')", String.class);

        assertThat(presents).doesNotContain("idx_messages_conversation", "idx_notifications_user");
        assertThat(presents).contains("idx_messages_created", "idx_notifications_non_lue", "idx_messages_auteur");
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', quoteCharacter = '"', value = {
        "messages|idx_messages_conversation_chrono|SELECT m.* FROM messages m WHERE m.conversation_id = '33333333-3333-3333-3333-333333333333' AND m.created_at <= TIMESTAMP '2026-01-01 10:00' AND (m.created_at < TIMESTAMP '2026-01-01 10:00' OR (m.created_at = TIMESTAMP '2026-01-01 10:00' AND m.id < 'ffffffff-ffff-ffff-ffff-ffffffffffff')) ORDER BY m.created_at DESC, m.id DESC LIMIT 51|created_at <=",
        "notifications|idx_notifications_destinataire_chrono|SELECT n.* FROM notifications n WHERE n.user_id = '11111111-1111-1111-1111-111111111111' AND n.created_at <= TIMESTAMP '2026-01-01 10:00' AND (n.created_at < TIMESTAMP '2026-01-01 10:00' OR (n.created_at = TIMESTAMP '2026-01-01 10:00' AND n.id < 'ffffffff-ffff-ffff-ffff-ffffffffffff')) ORDER BY n.created_at DESC, n.id DESC LIMIT 51|created_at <=",
        "comptes|idx_users_inscription|SELECT u.* FROM users u WHERE u.created_at <= TIMESTAMP '2026-01-01 10:00' AND (u.created_at < TIMESTAMP '2026-01-01 10:00' OR (u.created_at = TIMESTAMP '2026-01-01 10:00' AND u.id < 'ffffffff-ffff-ffff-ffff-ffffffffffff')) ORDER BY u.created_at DESC, u.id DESC LIMIT 51|created_at <="
    })
    @DisplayName("page suivante : lecture de l'index à partir de la position (borne en condition d'index), sans tri")
    void pageSuivanteParLIndex(String liste, String index, String requete, String borne) {
        String plan = expliquer(requete);

        assertThat(plan).as("lecture de la ligne entière, comme l'application").contains("Index Scan using " + index);
        assertThat(plan.lines().filter(ligne -> ligne.contains("Index Cond")).toList())
            .as("la borne est une condition d'index : %s", plan).anySatisfy(ligne -> assertThat(ligne).contains(borne));
        assertThat(plan).as("l'index rend l'ordre de la page : aucun tri").doesNotContain("Sort");
    }

    private String expliquer(String requete) {
        return base.execute((ConnectionCallback<String>) connexion -> {
            try (Statement instruction = connexion.createStatement()) {
                instruction.execute("SET enable_seqscan = off");
                instruction.execute("SET enable_bitmapscan = off");
                StringBuilder plan = new StringBuilder();
                try (ResultSet lignes = instruction.executeQuery("EXPLAIN " + requete)) {
                    while (lignes.next()) {
                        plan.append(lignes.getString(1)).append('\n');
                    }
                } finally {
                    instruction.execute("RESET enable_seqscan");
                    instruction.execute("RESET enable_bitmapscan");
                }
                return plan.toString();
            }
        });
    }
}
