package com.kartier.domain.model.pagination;

import com.kartier.domain.exception.CodeRefus;
import com.kartier.domain.exception.PaginationInvalideException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Curseur d'une liste (#32, ADR 0013) : la clé de tri complète (date, identifiant) du dernier élément rendu, écrite pour le
 * client en jeton opaque. Ce qu'il écrit se relit à l'identique ; tout autre jeton est refusé en 400, jamais en 500, et en
 * particulier une date qu'aucune colonne {@code TIMESTAMP} ne peut porter (le jeton n'est pas signé : il peut être forgé).
 */
class CurseurTest {

    private static final UUID ID = UUID.fromString("3f1c2b8e-6d4a-4c1e-9b7f-0a1b2c3d4e5f");

    @Nested
    @DisplayName("écriture puis lecture : la même position")
    class AllerRetour {

        @Test
        @DisplayName("date à la microseconde (précision de PostgreSQL)")
        void microsecondes() {
            Curseur curseur = new Curseur(LocalDateTime.of(2026, 12, 26, 10, 15, 30, 123_456_000), ID);

            assertThat(Curseur.lire(curseur.ecrire())).isEqualTo(curseur);
        }

        @Test
        @DisplayName("date sans secondes ni fraction : relue telle quelle (LocalDateTime#toString les omettrait)")
        void heureRonde() {
            Curseur curseur = new Curseur(LocalDateTime.of(2026, 1, 1, 0, 0), ID);

            assertThat(Curseur.lire(curseur.ecrire())).isEqualTo(curseur);
        }

        @Test
        @DisplayName("bornes acceptées : an 1 et 31 décembre 9999 à la dernière nanoseconde")
        void bornes() {
            Curseur premier = new Curseur(LocalDateTime.of(1, 1, 1, 0, 0), new UUID(0, 0));
            Curseur dernier = new Curseur(LocalDateTime.of(9999, 12, 31, 23, 59, 59, 999_999_999), new UUID(-1, -1));

            assertThat(Curseur.lire(premier.ecrire())).isEqualTo(premier);
            assertThat(Curseur.lire(dernier.ecrire())).isEqualTo(dernier);
        }

        @Test
        @DisplayName("jeton opaque sûr dans une URL : base64url sans remplissage, sans « + », « / » ni « = »")
        void jetonSurDansUneUrl() {
            String jeton = new Curseur(LocalDateTime.of(2026, 12, 26, 10, 15, 30, 123_456_000), new UUID(-1, -1)).ecrire();

            assertThat(jeton).matches("[A-Za-z0-9_-]{1,100}");
        }

        @Test
        @DisplayName("le jeton porte la version 1 de son format, la date ISO-8601 et l'identifiant canonique")
        void format() {
            String jeton = new Curseur(LocalDateTime.of(2026, 12, 26, 10, 15, 30, 123_456_000), ID).ecrire();

            assertThat(new String(Base64.getUrlDecoder().decode(jeton), StandardCharsets.UTF_8))
                .isEqualTo("1|2026-12-26T10:15:30.123456|3f1c2b8e-6d4a-4c1e-9b7f-0a1b2c3d4e5f");
        }
    }

    @Nested
    @DisplayName("jetons refusés : 400 PAGINATION_INVALIDE, quel que soit le défaut")
    class Refus {

        @ParameterizedTest(name = "« {0} »")
        @ValueSource(strings = {"", " ", "abc", "!!!!", "%%%", "====", "MXwyMDI2"})
        @DisplayName("jeton qui n'est pas du base64url, ou trop court pour une position")
        void illisible(String jeton) {
            exigerRefus(jeton);
        }

        @Test
        @DisplayName("jeton absent : erreur de programmation (le contrôleur ne lit un curseur que s'il est donné)")
        void absent() {
            assertThatThrownBy(() -> Curseur.lire(null)).isInstanceOf(NullPointerException.class);
        }

        @ParameterizedTest(name = "« {0} »")
        @ValueSource(strings = {
            "2|2026-12-26T10:15:30|3f1c2b8e-6d4a-4c1e-9b7f-0a1b2c3d4e5f",
            "|2026-12-26T10:15:30|3f1c2b8e-6d4a-4c1e-9b7f-0a1b2c3d4e5f",
            "2026-12-26T10:15:30|3f1c2b8e-6d4a-4c1e-9b7f-0a1b2c3d4e5f",
            "1|2026-12-26T10:15:30|3f1c2b8e-6d4a-4c1e-9b7f-0a1b2c3d4e5f|",
            "1|2026-12-26T10:15:30|3f1c2b8e-6d4a-4c1e-9b7f-0a1b2c3d4e5f|1",
            "1|2026-12-26 10:15:30|3f1c2b8e-6d4a-4c1e-9b7f-0a1b2c3d4e5f",
            "1|2026-13-26T10:15:30|3f1c2b8e-6d4a-4c1e-9b7f-0a1b2c3d4e5f",
            "1|2026-12-26T10:15:30+01:00|3f1c2b8e-6d4a-4c1e-9b7f-0a1b2c3d4e5f",
            "1||3f1c2b8e-6d4a-4c1e-9b7f-0a1b2c3d4e5f",
            "1|2026-12-26T10:15:30|",
            "1|2026-12-26T10:15:30|pas-un-uuid",
            "1|2026-12-26T10:15:30|1-1-1-1-1",
            "1|2026-12-26T10:15:30|3F1C2B8E-6D4A-4C1E-9B7F-0A1B2C3D4E5F",
            "1|2026-12-26T10:15:30|{3f1c2b8e-6d4a-4c1e-9b7f-0a1b2c3d4e5f}"
        })
        @DisplayName("contenu décodé qui n'est pas une position écrite par le serveur")
        void contenuInvalide(String contenu) {
            exigerRefus(encoder(contenu));
        }

        @ParameterizedTest(name = "« {0} »")
        @ValueSource(strings = {
            "1|+10000-01-01T00:00:00|3f1c2b8e-6d4a-4c1e-9b7f-0a1b2c3d4e5f",
            "1|+999999999-12-31T23:59:59.999999999|3f1c2b8e-6d4a-4c1e-9b7f-0a1b2c3d4e5f",
            "1|0000-12-31T23:59:59|3f1c2b8e-6d4a-4c1e-9b7f-0a1b2c3d4e5f",
            "1|-0001-01-01T00:00:00|3f1c2b8e-6d4a-4c1e-9b7f-0a1b2c3d4e5f",
            "1|-999999999-01-01T00:00:00|3f1c2b8e-6d4a-4c1e-9b7f-0a1b2c3d4e5f"
        })
        @DisplayName("date forgée hors des années 1 à 9999 : refusée avant d'atteindre la base (qui répondrait 500)")
        void dateHorsBornes(String contenu) {
            exigerRefus(encoder(contenu));
        }

        @Test
        @DisplayName("jeton très long : refusé comme les autres, sans erreur interne")
        void tresLong() {
            exigerRefus("A".repeat(10_000));
        }

        @Test
        @DisplayName("le message nomme le paramètre et ne renvoie pas le jeton reçu")
        void messageSansLaValeurRecue() {
            String jeton = encoder("1|2026-12-26T10:15:30|secret-du-client");

            assertThatThrownBy(() -> Curseur.lire(jeton))
                .isInstanceOf(PaginationInvalideException.class)
                .hasMessageContaining("« curseur »")
                .hasMessageNotContaining(jeton)
                .hasMessageNotContaining("secret-du-client");
        }

        private static void exigerRefus(String jeton) {
            assertThatThrownBy(() -> Curseur.lire(jeton))
                .isInstanceOf(PaginationInvalideException.class)
                .satisfies(e -> assertThat(((PaginationInvalideException) e).getCode()).isEqualTo(CodeRefus.PAGINATION_INVALIDE));
        }

        private static String encoder(String contenu) {
            return Base64.getUrlEncoder().withoutPadding().encodeToString(contenu.getBytes(StandardCharsets.UTF_8));
        }
    }

    @Test
    @DisplayName("date et identifiant obligatoires")
    void composantesObligatoires() {
        LocalDateTime date = LocalDateTime.of(2026, 1, 1, 0, 0);

        assertThatThrownBy(() -> new Curseur(null, ID)).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new Curseur(date, null)).isInstanceOf(NullPointerException.class);
    }
}
