package com.kartier.web.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.stereotype.Component;

/**
 * Déclare le schéma de sécurité {@value #NOM} dans l'OpenAPI (#37). Dix-huit contrôleurs référencent déjà
 * {@code @SecurityRequirement(name = "bearerAuth")}, mais rien ne décrivait ce nom : Swagger UI n'affichait donc
 * aucun bouton « Authorize », et un lecteur du contrat ne savait pas quel type de jeton fournir.
 *
 * <p>Le schéma est ajouté aux composants, et <strong>pas</strong> en exigence globale
 * ({@code OpenAPI.addSecurityItem}) : une exigence globale marquerait aussi {@code /auth/register} et
 * {@code /auth/login} comme protégés, alors qu'ils sont publics par construction. Chaque opération garde donc la
 * sienne, celle que les contrôleurs annoncent déjà.
 */
@Component
public class DocumentationSecuriteOpenApi implements OpenApiCustomizer {

    /** Doit rester identique au nom annoncé par les {@code @SecurityRequirement} des contrôleurs. */
    public static final String NOM = "bearerAuth";

    @Override
    public void customise(OpenAPI openApi) {
        if (openApi.getComponents() == null) {
            openApi.setComponents(new Components());
        }
        openApi.getComponents().addSecuritySchemes(NOM, new SecurityScheme()
            .type(SecurityScheme.Type.HTTP)
            .scheme("bearer")
            .bearerFormat("JWT")
            .in(SecurityScheme.In.HEADER)
            .name("Authorization")
            .description("Jeton JWT obtenu par POST /api/v1/auth/login, à coller seul : Swagger UI ajoute "
                + "lui-même le préfixe « Bearer ». Le jeton expire après 24 h (kartier.jwt.expiration) et est "
                + "révoqué par un changement de rôle, une désactivation ou une réactivation du compte (#29)."));
    }
}
