package com.kartier.web.config;

import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Le schéma de sécurité publié porte le nom que les contrôleurs référencent, sinon « Authorize » ne s'affiche pas (#37). */
class DocumentationSecuriteOpenApiTest {

    private final DocumentationSecuriteOpenApi documentation = new DocumentationSecuriteOpenApi();

    @Test
    @DisplayName("le schéma bearerAuth est publié, en HTTP bearer JWT")
    void schemaPublie() {
        OpenAPI api = new OpenAPI();

        documentation.customise(api);

        SecurityScheme schema = api.getComponents().getSecuritySchemes().get("bearerAuth");
        assertThat(schema).isNotNull();
        assertThat(schema.getType()).isEqualTo(SecurityScheme.Type.HTTP);
        assertThat(schema.getScheme()).isEqualTo("bearer");
        assertThat(schema.getBearerFormat()).isEqualTo("JWT");
        assertThat(schema.getDescription()).contains("/api/v1/auth/login");
    }

    @Test
    @DisplayName("des composants déjà peuplés ne sont pas écrasés")
    void composantsPreserves() {
        OpenAPI api = new OpenAPI().components(new Components().addSchemas("Existant", new io.swagger.v3.oas.models.media.Schema<>()));

        documentation.customise(api);

        assertThat(api.getComponents().getSchemas()).containsKey("Existant");
        assertThat(api.getComponents().getSecuritySchemes()).containsKey("bearerAuth");
    }

    /**
     * Le lien entre le schéma et les opérations tient à une chaîne de caractères : si un contrôleur écrivait
     * « bearer-auth » ou « jwt », son bouton « Authorize » disparaîtrait sans que rien n'échoue. Ce test lit donc
     * les annotations réelles des contrôleurs plutôt que de faire confiance à une relecture.
     */
    @Test
    @DisplayName("tous les @SecurityRequirement des contrôleurs nomment exactement ce schéma")
    void nomsCoherents() {
        ClassPathScanningCandidateComponentProvider scanner = new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter(new AnnotationTypeFilter(RestController.class));

        List<String> nomsReferences = new ArrayList<>();
        int controleursAnnotes = 0;
        for (var definition : scanner.findCandidateComponents("com.kartier.web.controller")) {
            Class<?> controleur;
            try {
                controleur = Class.forName(definition.getBeanClassName());
            } catch (ClassNotFoundException introuvable) {
                throw new AssertionError("contrôleur introuvable : " + definition.getBeanClassName(), introuvable);
            }
            List<String> noms = new ArrayList<>();
            SecurityRequirement surClasse = controleur.getAnnotation(SecurityRequirement.class);
            if (surClasse != null) {
                noms.add(surClasse.name());
            }
            for (var methode : controleur.getDeclaredMethods()) {
                for (SecurityRequirement exigence : methode.getAnnotationsByType(SecurityRequirement.class)) {
                    noms.add(exigence.name());
                }
            }
            if (!noms.isEmpty()) {
                controleursAnnotes++;
                nomsReferences.addAll(noms);
            }
        }

        assertThat(controleursAnnotes).as("des contrôleurs doivent bien exiger un jeton").isPositive();
        assertThat(nomsReferences).as("un nom qui diverge ferait disparaître le bouton Authorize en silence")
            .isNotEmpty()
            .containsOnly(DocumentationSecuriteOpenApi.NOM);
    }
}
