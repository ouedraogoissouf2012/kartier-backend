package com.kartier.domain.model;

import java.nio.charset.StandardCharsets;

/**
 * Exigences d'un mot de passe Kartier (#35), en UNE seule source de vérité : l'inscription
 * ({@code RegisterRequest}) et l'amorçage administrateur ({@code AmorcerAdministrateurService}) s'y réfèrent,
 * pour qu'aucun chemin ne reste sur une règle plus faible que l'autre.
 *
 * <p>La borne haute se compte en <strong>octets UTF-8</strong>, pas en caractères : BCrypt tronque
 * silencieusement au-delà de 72 octets, donc un mot de passe plus long aurait une fin jamais vérifiée —
 * deux mots de passe partageant leurs 72 premiers octets ouvriraient le même compte. Un mot de passe
 * d'accents ou d'emojis atteint cette borne bien avant 72 caractères (« é » pèse 2 octets, « 🔐 » 4).
 *
 * <p>Aucun message d'erreur ne contient la valeur reçue.
 */
public final class PolitiqueMotDePasse {

    /** Longueur minimale, alignée sur celle que l'amorçage administrateur exigeait déjà. */
    public static final int LONGUEUR_MINIMALE = 12;

    /** Au-delà, BCrypt ignore la fin du mot de passe. */
    public static final int OCTETS_MAXIMUM = 72;

    private PolitiqueMotDePasse() {
    }

    /** {@code true} si le mot de passe respecte la politique, sans rien lever. */
    public static boolean conforme(String motDePasse) {
        if (motDePasse == null || motDePasse.isBlank()) {
            return false;
        }
        return motDePasse.length() >= LONGUEUR_MINIMALE
            && motDePasse.getBytes(StandardCharsets.UTF_8).length <= OCTETS_MAXIMUM;
    }

    /**
     * Vérifie la politique et refuse sinon.
     *
     * @throws IllegalArgumentException si le mot de passe est absent, trop court ou trop long
     */
    public static void exiger(String motDePasse) {
        if (motDePasse == null || motDePasse.isBlank()) {
            throw new IllegalArgumentException("Le mot de passe est obligatoire et doit contenir au moins "
                + LONGUEUR_MINIMALE + " caractères");
        }
        if (motDePasse.length() < LONGUEUR_MINIMALE) {
            throw new IllegalArgumentException(
                "Le mot de passe doit contenir au moins " + LONGUEUR_MINIMALE + " caractères");
        }
        if (motDePasse.getBytes(StandardCharsets.UTF_8).length > OCTETS_MAXIMUM) {
            throw new IllegalArgumentException("Le mot de passe dépasse " + OCTETS_MAXIMUM
                + " octets une fois encodé en UTF-8 : au-delà, sa fin ne serait pas vérifiée");
        }
    }
}
