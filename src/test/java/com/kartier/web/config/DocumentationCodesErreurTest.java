package com.kartier.web.config;

import com.kartier.domain.exception.CodeRefus;
import com.kartier.web.dto.response.CodeErreurHttp;
import com.kartier.web.dto.response.ErrorResponse;
import io.swagger.v3.core.converter.ModelConverters;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.media.Schema;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/** Le contrat publié du champ {@code code} d'une erreur est la liste exacte des codes, tirée des énumérations (#28). */
class DocumentationCodesErreurTest {

    private final DocumentationCodesErreur documentation = new DocumentationCodesErreur();

    @Test
    @DisplayName("schéma ErrorResponse déjà publié : ses cinq champs, et le code énumère tous les codes HTTP et du domaine")
    void schemaExistant() {
        OpenAPI api = new OpenAPI().components(new Components());
        api.getComponents().setSchemas(new LinkedHashMap<>(ModelConverters.getInstance().read(ErrorResponse.class)));

        documentation.customise(api);

        Schema<?> schema = api.getComponents().getSchemas().get("ErrorResponse");
        assertThat(schema.getProperties()).containsOnlyKeys("status", "code", "message", "timestamp", "correlationId");
        assertThat(schema.getProperties().get("code").getEnum()).map(Object::toString)
            .containsExactlyElementsOf(DocumentationCodesErreur.codes())
            .contains("ERREUR_INTERNE", "ROUTE_INCONNUE", "ACCES_REFUSE", "TRANSITION_STATUT_INVALIDE");
    }

    @Test
    @DisplayName("aucune opération ne référence encore le schéma : il est ajouté, avec les codes")
    void schemaAbsent() {
        OpenAPI api = new OpenAPI();

        documentation.customise(api);

        Schema<?> schema = api.getComponents().getSchemas().get("ErrorResponse");
        Schema<?> code = schema.getProperties().get("code");
        assertThat(code.getEnum()).hasSize(CodeErreurHttp.values().length + CodeRefus.values().length);
    }

    @Test
    @DisplayName("codes publiés : ceux de la couche HTTP puis ceux du domaine, chacun une seule fois")
    void codes() {
        assertThat(DocumentationCodesErreur.codes())
            .doesNotHaveDuplicates()
            .containsExactlyElementsOf(Stream.concat(Stream.of(CodeErreurHttp.values()), Stream.of(CodeRefus.values()))
                .map(Enum::name).toList());
    }
}
