package com.kartier.web.pagination;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.headers.Header;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.parameters.Parameter;
import io.swagger.v3.oas.models.responses.ApiResponse;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Objects;

/**
 * Publie dans l'OpenAPI l'en-tête {@value PaginationHttp#ENTETE_CURSEUR_SUIVANT} sur la réponse 200 de chaque liste
 * paginée (#32, ADR 0013) : toute opération qui prend le paramètre de requête {@value PaginationHttp#CURSEUR}. Une liste
 * paginée ajoutée plus tard est documentée sans autre modification.
 */
@Component
public class DocumentationPagination implements OpenApiCustomizer {

    @Override
    public void customise(OpenAPI openApi) {
        if (openApi.getPaths() == null) {
            return;
        }
        openApi.getPaths().values().stream()
            .flatMap(chemin -> chemin.readOperations().stream())
            .filter(DocumentationPagination::estPaginee)
            .map(operation -> operation.getResponses() == null ? null : operation.getResponses().get("200"))
            .filter(Objects::nonNull)
            .forEach(DocumentationPagination::documenterEntete);
    }

    private static boolean estPaginee(Operation operation) {
        List<Parameter> parametres = operation.getParameters();
        return parametres != null && parametres.stream()
            .anyMatch(p -> "query".equals(p.getIn()) && PaginationHttp.CURSEUR.equals(p.getName()));
    }

    private static void documenterEntete(ApiResponse ok) {
        ok.addHeaderObject(PaginationHttp.ENTETE_CURSEUR_SUIVANT,
            new Header().description(PaginationHttp.DESCRIPTION_ENTETE).schema(new StringSchema()));
    }
}
