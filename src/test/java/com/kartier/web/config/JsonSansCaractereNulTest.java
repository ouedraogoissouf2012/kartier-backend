package com.kartier.web.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Refus du caractère nul dans les textes d'un corps JSON (#28) : PostgreSQL ne peut pas l'enregistrer, et il provoquait un
 * 500 à l'écriture. Tout le reste de la lecture des textes est celle de Jackson, inchangée.
 */
class JsonSansCaractereNulTest {

    record Corps(String titre, List<String> etiquettes, Interne interne) {
    }

    record Interne(String nom) {
    }

    private final ObjectMapper json = JsonMapper.builder().addModule(new JsonSansCaractereNul()).build();

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
        "{\"titre\": \"\\u0000\"}",
        "{\"titre\": \"Fuite\\u0000 sous l'évier\"}",
        "{\"etiquettes\": [\"ok\", \"a\\u0000\"]}",
        "{\"interne\": {\"nom\": \"\\u0000nom\"}}"})
    @DisplayName("un texte qui contient U+0000 est refusé, où qu'il soit dans le corps, avec le chemin du champ")
    void caractereNulRefuse(String corps) {
        assertThatThrownBy(() -> json.readValue(corps, Corps.class))
            .isInstanceOf(JsonSansCaractereNul.CaractereNulException.class)
            .satisfies(erreur -> assertThat(((JsonSansCaractereNul.CaractereNulException) erreur).getPath()).isNotEmpty());
    }

    @Test
    @DisplayName("textes ordinaires, accents, sauts de ligne, autres caractères de contrôle, nombre lu comme texte, null : inchangés")
    void lectureStandardInchangee() throws Exception {
        Corps corps = json.readValue(
            "{\"titre\": \"Évier\\nfuite\\t\\u0001 très urgente\", \"etiquettes\": [12, null], \"interne\": {\"nom\": null}}",
            Corps.class);

        assertThat(corps.titre()).isEqualTo("Évier\nfuite\t\u0001 très urgente");
        assertThat(corps.etiquettes()).containsExactly("12", null);
        assertThat(corps.interne().nom()).isNull();
    }

    @Test
    @DisplayName("les textes d'une table de valeurs sont contrôlés aussi")
    void tableDeValeurs() {
        assertThatThrownBy(() -> json.readValue("{\"cle\": \"valeur\\u0000\"}", Map.class))
            .isInstanceOf(JsonSansCaractereNul.CaractereNulException.class);
    }
}
