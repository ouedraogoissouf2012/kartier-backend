package com.kartier.bootstrap.config;

import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Origines navigateur autorisées (#34) : UNE liste, pour le CORS de l'API ({@link SecurityConfig}) et pour la poignée de
 * main du WebSocket {@code /ws} ({@link WebSocketConfig}), comparée à l'identique à l'en-tête {@code Origin} dans les deux
 * cas. Un client natif (application mobile) n'envoie pas cet en-tête et n'est pas concerné.
 *
 * <p>Validée au démarrage par Spring Boot ({@code @Validated}) : une configuration fausse refuse le démarrage, en citant
 * chaque origine fautive et la règle qu'elle enfreint, au lieu d'un client web bloqué sans explication. Refusés :
 * <ul>
 *   <li>une liste vide (en production, {@code KARTIER_CORS_ORIGINES} n'a pas de valeur par défaut) ;</li>
 *   <li>un joker ({@code *}, #22) : chaque origine est nommée ;</li>
 *   <li>une valeur qui n'est pas une origine {@code http(s)://hôte[:port]} (dont {@code null}, envoyée par les documents
 *       isolés et les fichiers locaux) ;</li>
 *   <li>une origine qui ne s'écrit pas comme le navigateur l'envoie (majuscules, chemin, barre oblique finale, port par
 *       défaut) : elle ne correspondrait à aucune requête ; le message donne la forme à écrire ;</li>
 *   <li>{@code http://} quand {@code exigerHttps} est vrai : par défaut, et toujours dans le profil {@code prod}.</li>
 * </ul>
 * Décisions : ADR 0015.
 *
 * @param originesAutorisees origines, sans espaces autour ni entrée vide (une virgule en trop est sans effet)
 * @param exigerHttps        refuser les origines {@code http://} (faux dans le profil {@code dev} seulement)
 */
@ConfigurationProperties(prefix = "kartier.cors")
@Validated
@OriginesNavigateur.Valides
public record OriginesNavigateur(List<String> originesAutorisees, @DefaultValue("true") boolean exigerHttps) {

    public OriginesNavigateur {
        originesAutorisees = originesAutorisees == null ? List.of()
            : originesAutorisees.stream().map(String::strip).filter(origine -> !origine.isEmpty()).toList();
    }

    /** Une raison par origine fautive, dans l'ordre de la liste ; vide si la configuration est valide. */
    private List<String> problemes() {
        if (originesAutorisees.isEmpty()) {
            return List.of("aucune origine navigateur : définir KARTIER_CORS_ORIGINES, origines du client web séparées par "
                + "des virgules (exemple : https://admin.exemple.ci)");
        }
        List<String> problemes = new ArrayList<>();
        originesAutorisees.forEach(origine -> probleme(origine).ifPresent(problemes::add));
        return problemes;
    }

    private Optional<String> probleme(String origine) {
        if (origine.contains("*")) {
            return Optional.of("« " + origine + " » : joker refusé, lister chaque origine");
        }
        Optional<String> canonique = formeCanonique(origine);
        if (canonique.isEmpty()) {
            return Optional.of("« " + origine + " » n'est pas une origine http(s) : attendu schéma://hôte[:port] "
                + "(exemple : https://admin.exemple.ci)");
        }
        if (!canonique.get().equals(origine)) {
            return Optional.of("« " + origine + " » : écrire « " + canonique.get() + " », comme le navigateur l'envoie "
                + "(minuscules, sans chemin, sans barre oblique finale ni port par défaut)");
        }
        if (exigerHttps && origine.startsWith("http://")) {
            return Optional.of("« " + origine + " » : https obligatoire dans ce profil (kartier.cors.exiger-https)");
        }
        return Optional.empty();
    }

    /**
     * L'origine telle qu'un navigateur la sérialise dans l'en-tête {@code Origin} (RFC 6454) : schéma et hôte en minuscules,
     * port seulement s'il n'est pas celui du schéma, rien d'autre. Vide si la valeur n'est pas une URL {@code http(s)} avec
     * un hôte et un port valides.
     */
    private static Optional<String> formeCanonique(String valeur) {
        URI uri;
        try {
            uri = new URI(valeur);
        } catch (URISyntaxException e) {
            return Optional.empty();
        }
        if (uri.getScheme() == null || uri.getHost() == null) {
            return Optional.empty();
        }
        String schema = uri.getScheme().toLowerCase(Locale.ROOT);
        int port = uri.getPort();
        if (!(schema.equals("http") || schema.equals("https")) || port == 0 || port > 65_535) {
            return Optional.empty();
        }
        boolean portDuSchema = port == -1 || (schema.equals("http") && port == 80) || (schema.equals("https") && port == 443);
        return Optional.of(schema + "://" + uri.getHost().toLowerCase(Locale.ROOT) + (portDuSchema ? "" : ":" + port));
    }

    /** Contrainte de la configuration entière : les règles portent sur la liste ET sur {@code exigerHttps}. */
    @Documented
    @Target(ElementType.TYPE)
    @Retention(RetentionPolicy.RUNTIME)
    @Constraint(validatedBy = Validateur.class)
    public @interface Valides {

        String message() default "origines navigateur invalides";

        Class<?>[] groups() default {};

        Class<? extends Payload>[] payload() default {};
    }

    /**
     * Une violation par problème, rattachée à la propriété {@code originesAutorisees} : au refus de démarrer, Spring Boot
     * l'affiche avec le nom de la propriété, la liste lue et la ligne du fichier de configuration qui la lit.
     */
    public static class Validateur implements ConstraintValidator<Valides, OriginesNavigateur> {

        @Override
        public boolean isValid(OriginesNavigateur origines, ConstraintValidatorContext contexte) {
            List<String> problemes = origines.problemes();
            if (problemes.isEmpty()) {
                return true;
            }
            contexte.disableDefaultConstraintViolation();
            problemes.forEach(probleme -> contexte.buildConstraintViolationWithTemplate(litteral(probleme))
                .addPropertyNode("originesAutorisees")
                .addConstraintViolation());
            return false;
        }

        /**
         * Un message de violation est un modèle : {@code {…}} et {@code ${…}} y seraient interprétés. La valeur configurée
         * y est citée telle quelle, caractères spéciaux échappés.
         */
        private static String litteral(String message) {
            return message.replace("\\", "\\\\").replace("{", "\\{").replace("}", "\\}").replace("$", "\\$");
        }
    }
}
