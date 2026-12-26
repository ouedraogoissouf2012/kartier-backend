package com.kartier.web.pagination;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.Paths;
import io.swagger.v3.oas.models.parameters.Parameter;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.responses.ApiResponses;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

/**
 * L'OpenAPI annonce l'en-tête X-Curseur-Suivant sur la réponse 200 de toute opération qui prend le paramètre de requête
 * {@code curseur}, et seulement là (#32).
 */
class DocumentationPaginationTest {

    @Test
    @DisplayName("opération paginée : en-tête documenté sur la réponse 200, pas sur les autres réponses")
    void operationPaginee() {
        Operation liste = operation(new Parameter().in("query").name("curseur"));
        OpenAPI api = api("/liste", new PathItem().get(liste));

        new DocumentationPagination().customise(api);

        assertThat(liste.getResponses().get("200").getHeaders()).containsOnlyKeys("X-Curseur-Suivant");
        assertThat(liste.getResponses().get("200").getHeaders().get("X-Curseur-Suivant").getDescription())
            .isEqualTo(PaginationHttp.DESCRIPTION_ENTETE);
        assertThat(liste.getResponses().get("400").getHeaders()).isNull();
    }

    @Test
    @DisplayName("opérations sans curseur (un paramètre de chemin du même nom, d'autres paramètres, aucun) : rien n'est ajouté")
    void operationsNonPaginees() {
        Operation cheminHomonyme = operation(new Parameter().in("path").name("curseur"));
        Operation autre = operation(new Parameter().in("query").name("taille"));
        Operation sansParametre = operation();
        OpenAPI api = api("/a", new PathItem().get(cheminHomonyme).post(autre));
        api.getPaths().addPathItem("/b", new PathItem().get(sansParametre));

        new DocumentationPagination().customise(api);

        assertThat(cheminHomonyme.getResponses().get("200").getHeaders()).isNull();
        assertThat(autre.getResponses().get("200").getHeaders()).isNull();
        assertThat(sansParametre.getResponses().get("200").getHeaders()).isNull();
    }

    @Test
    @DisplayName("contrat vide ou opération sans réponse 200 : rien à faire, sans erreur")
    void contratIncomplet() {
        Operation sansReponses = new Operation().addParametersItem(new Parameter().in("query").name("curseur"));
        Operation sans200 = new Operation().addParametersItem(new Parameter().in("query").name("curseur"))
            .responses(new ApiResponses().addApiResponse("400", new ApiResponse()));

        assertThatCode(() -> new DocumentationPagination().customise(new OpenAPI())).doesNotThrowAnyException();
        assertThatCode(() -> new DocumentationPagination().customise(api("/x", new PathItem().get(sansReponses).put(sans200))))
            .doesNotThrowAnyException();
        assertThat(sans200.getResponses().get("400").getHeaders()).isNull();
    }

    private static Operation operation(Parameter... parametres) {
        Operation operation = new Operation().responses(new ApiResponses()
            .addApiResponse("200", new ApiResponse().description("OK"))
            .addApiResponse("400", new ApiResponse().description("Refus")));
        for (Parameter parametre : parametres) {
            operation.addParametersItem(parametre);
        }
        return operation;
    }

    private static OpenAPI api(String chemin, PathItem item) {
        return new OpenAPI().paths(new Paths().addPathItem(chemin, item));
    }
}
