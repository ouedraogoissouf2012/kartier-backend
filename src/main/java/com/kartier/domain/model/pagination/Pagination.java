package com.kartier.domain.model.pagination;

import com.kartier.domain.exception.PaginationInvalideException;

import java.util.Optional;

/**
 * Lecture d'une page d'une liste (#32, ADR 0013) : au plus {@code taille} éléments, après la position {@code apres}
 * (première page si elle est absente).
 *
 * <ul>
 *   <li><b>{@value #TAILLE_PAR_DEFAUT} par défaut</b> : un client qui ne donne rien (tous ceux d'avant #32) reçoit les
 *       {@value #TAILLE_PAR_DEFAUT} premiers éléments de la liste, au lieu de la liste entière ;</li>
 *   <li><b>{@value #TAILLE_MAX} au plus</b> : la réponse, la mémoire du serveur et les données mobiles restent bornées ;
 *       une taille hors de [1, {@value #TAILLE_MAX}] est refusée (400), jamais ramenée en silence à la borne.</li>
 * </ul>
 *
 * @param taille nombre maximal d'éléments de la page
 * @param apres  position du dernier élément de la page précédente, ou {@code null} pour la première page
 */
public record Pagination(int taille, Curseur apres) {

    public static final int TAILLE_PAR_DEFAUT = 50;
    public static final int TAILLE_MAX = 100;

    /** @throws PaginationInvalideException si {@code taille} est hors de [1, {@value #TAILLE_MAX}] */
    public Pagination {
        if (taille < 1 || taille > TAILLE_MAX) {
            throw PaginationInvalideException.taille();
        }
    }

    /** La première page, de la taille par défaut. */
    public static Pagination premiere() {
        return new Pagination(TAILLE_PAR_DEFAUT, null);
    }

    /**
     * La page demandée par un client.
     *
     * @param taille  taille demandée, ou {@code null} pour la taille par défaut
     * @param curseur jeton rendu par la page précédente, ou {@code null} pour la première page ; un jeton vide n'est pas
     *                absent : il est refusé
     * @throws PaginationInvalideException si la taille est hors bornes ou si le curseur est illisible
     */
    public static Pagination de(Integer taille, String curseur) {
        Curseur apres = curseur == null ? null : Curseur.lire(curseur);
        return new Pagination(taille == null ? TAILLE_PAR_DEFAUT : taille, apres);
    }

    /** La position après laquelle lire ; vide pour la première page. */
    public Optional<Curseur> curseur() {
        return Optional.ofNullable(apres);
    }
}
