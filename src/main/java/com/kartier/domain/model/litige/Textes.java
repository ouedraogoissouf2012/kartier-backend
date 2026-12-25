package com.kartier.domain.model.litige;

import com.kartier.domain.exception.LitigeInvalideException;

/** Contrôle des textes libres d'un litige : description de l'auteur, motivation de l'administrateur. */
final class Textes {

    private Textes() {
    }

    /**
     * @param champ libellé en tête de phrase (« La description du litige »)
     * @return le texte sans espaces de bord
     * @throws LitigeInvalideException si le texte est absent, hors bornes, ou contient un caractère de contrôle
     */
    static String valide(String texte, String champ, int longueurMin, int longueurMax) {
        String net = texte == null ? "" : texte.strip();
        if (net.isEmpty()) {
            throw new LitigeInvalideException(champ + " est obligatoire");
        }
        if (net.chars().anyMatch(Textes::estUnCaractereDeControleInterdit)) {
            throw new LitigeInvalideException(champ + " contient un caractère de contrôle non autorisé");
        }
        if (net.length() < longueurMin) {
            throw new LitigeInvalideException(champ + " doit compter au moins " + longueurMin + " caractères ("
                + net.length() + ")");
        }
        if (net.length() > longueurMax) {
            throw new LitigeInvalideException(champ + " dépasse " + longueurMax + " caractères (" + net.length() + ")");
        }
        return net;
    }

    /**
     * Caractères de contrôle refusés, sauf la mise en forme d'un texte (saut de ligne, retour chariot, tabulation) :
     * PostgreSQL refuse l'octet nul, et l'erreur finirait en 500 (même règle que les devis, #49).
     */
    private static boolean estUnCaractereDeControleInterdit(int caractere) {
        return Character.isISOControl(caractere) && caractere != '\n' && caractere != '\r' && caractere != '\t';
    }
}
