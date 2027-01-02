package com.kartier.application.securite;

import com.kartier.domain.exception.InvalidCredentialsException;
import org.springframework.stereotype.Component;

import java.util.Locale;
import java.util.Objects;
import java.util.function.Supplier;

/**
 * Entoure une tentative de connexion de la limitation de débit (#35) : deux clés sont surveillées en parallèle,
 * l'adresse IP d'où vient la requête et le compte visé. Bloquer sur les deux est nécessaire — la seule IP laisse
 * passer un botnet qui vise un compte unique, et le seul compte laisse une machine balayer mille comptes.
 *
 * <p>Seul un échec d'identifiants compte. Un compte désactivé n'est pas un essai de devinette et n'alimente pas
 * le compteur, sinon désactiver un compte suffirait à faire bloquer l'IP de son titulaire légitime.
 *
 * <p>Le contrôleur ne porte ainsi aucune logique : il fournit l'adresse, le courriel et l'appel à protéger.
 */
@Component
public class GardeTentativesConnexion {

    private final LimiteurTentativesConnexion limiteur;

    public GardeTentativesConnexion(LimiteurTentativesConnexion limiteur) {
        this.limiteur = Objects.requireNonNull(limiteur, "limiteur");
    }

    /**
     * Vérifie les deux clés, exécute la connexion, puis remet les compteurs à zéro en cas de succès.
     *
     * @throws com.kartier.domain.exception.TropDeTentativesException si l'une des deux clés a atteint le seuil
     */
    public <T> T sousSurveillance(String adresseIp, String email, Supplier<T> connexion) {
        String cleIp = cle("ip", adresseIp);
        String cleCompte = cle("compte", email == null ? null : email.trim().toLowerCase(Locale.ROOT));
        limiteur.verifier(cleIp);
        limiteur.verifier(cleCompte);
        try {
            T resultat = connexion.get();
            limiteur.succes(cleIp);
            limiteur.succes(cleCompte);
            return resultat;
        } catch (InvalidCredentialsException identifiantsInvalides) {
            limiteur.echec(cleIp);
            limiteur.echec(cleCompte);
            throw identifiantsInvalides;
        }
    }

    /** Préfixe le type de clé : une IP et un courriel ne doivent jamais partager un compteur. */
    private static String cle(String type, String valeur) {
        return type + ":" + (valeur == null || valeur.isBlank() ? "(absent)" : valeur);
    }
}
