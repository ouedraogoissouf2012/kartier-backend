package com.kartier.web.config;

import com.kartier.domain.exception.CodeRefus;
import com.kartier.web.dto.response.CodeErreurHttp;
import com.kartier.web.dto.response.ErrorResponse;
import io.swagger.v3.core.converter.ModelConverters;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.media.Schema;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.stream.Stream;

/**
 * Publie dans l'OpenAPI la liste exacte des valeurs du champ {@code code} d'{@link ErrorResponse} (#28) : la réunion de
 * {@link CodeErreurHttp} (couche HTTP) et de {@link CodeRefus} (refus du domaine), tirée des énumérations elles-mêmes. Un
 * code ajouté au domaine apparaît dans le contrat sans autre modification.
 */
@Component
public class DocumentationCodesErreur implements OpenApiCustomizer {

    static final String SCHEMA = "ErrorResponse";

    /** Toutes les valeurs possibles du champ {@code code}, celles de la couche HTTP d'abord. */
    public static List<String> codes() {
        return Stream.concat(Stream.of(CodeErreurHttp.values()).map(Enum::name), Stream.of(CodeRefus.values()).map(Enum::name))
            .toList();
    }

    @Override
    @SuppressWarnings("unchecked")
    public void customise(OpenAPI openApi) {
        if (openApi.getComponents() == null) {
            openApi.setComponents(new Components());
        }
        Components composants = openApi.getComponents();
        if (composants.getSchemas() == null || !composants.getSchemas().containsKey(SCHEMA)) {
            ModelConverters.getInstance().read(ErrorResponse.class).forEach(composants::addSchemas);
        }
        Schema<String> code = (Schema<String>) composants.getSchemas().get(SCHEMA).getProperties().get("code");
        code.setEnum(codes());
    }
}
