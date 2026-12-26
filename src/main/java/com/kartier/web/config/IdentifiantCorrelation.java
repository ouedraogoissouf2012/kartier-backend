package com.kartier.web.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.UUID;

/**
 * Identifiant de corrélation de chaque requête HTTP (#28). Tiré au hasard par le serveur, il est :
 * <ul>
 *   <li>renvoyé dans l'en-tête {@value #ENTETE} de toute réponse, et dans le champ {@code correlationId} de tout corps
 *       d'erreur ({@code ErrorResponse}) ;</li>
 *   <li>placé dans le contexte de journalisation (MDC, clé {@value #CLE_MDC}) pendant tout le traitement : chaque ligne du
 *       journal écrite pour la requête le porte (motif {@code logging.pattern.level}), et la ligne ERROR d'une erreur
 *       interne aussi. Un utilisateur qui transmet l'identifiant affiché permet de retrouver la trace exacte.</li>
 * </ul>
 * Un identifiant envoyé par le client est ignoré : il serait écrit tel quel dans le journal (lignes forgées, valeurs
 * dupliquées pour brouiller une enquête). Placé en tête de la chaîne, avant la sécurité, pour que toute réponse le porte.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 1)
public class IdentifiantCorrelation extends OncePerRequestFilter {

    /** En-tête de réponse qui porte l'identifiant. */
    public static final String ENTETE = "X-Correlation-Id";

    /** Clé du contexte de journalisation (MDC). */
    public static final String CLE_MDC = "correlationId";

    private static final String ATTRIBUT = IdentifiantCorrelation.class.getName();

    /**
     * Identifiant de la requête en cours. Si le filtre ne l'a pas encore posé (requête traitée hors de la chaîne de
     * filtres, test d'un composant isolé), il est créé et attaché à la requête : tout appel ultérieur rend le même.
     */
    public static String de(HttpServletRequest requete) {
        Object existant = requete.getAttribute(ATTRIBUT);
        if (existant instanceof String identifiant) {
            return identifiant;
        }
        String identifiant = UUID.randomUUID().toString();
        requete.setAttribute(ATTRIBUT, identifiant);
        return identifiant;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest requete, HttpServletResponse reponse, FilterChain suite)
        throws ServletException, IOException {
        String identifiant = de(requete);
        reponse.setHeader(ENTETE, identifiant);
        MDC.put(CLE_MDC, identifiant);
        try {
            suite.doFilter(requete, reponse);
        } finally {
            MDC.remove(CLE_MDC);
        }
    }
}
