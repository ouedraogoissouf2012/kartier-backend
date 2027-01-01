package com.kartier.web.pagination;

import com.kartier.domain.exception.PaginationInvalideException;
import com.kartier.domain.model.pagination.Pagination;
import com.kartier.domain.model.pagination.Tranche;
import org.springframework.http.ResponseEntity;

import java.util.List;

/**
 * Contrat HTTP des listes paginées (#32, ADR 0013), le même pour toutes :
 * <ul>
 *   <li>paramètres facultatifs {@value #TAILLE} (1 à {@value Pagination#TAILLE_MAX}, {@value Pagination#TAILLE_PAR_DEFAUT}
 *       par défaut) et {@value #CURSEUR} (jeton opaque rendu par la page précédente) ;</li>
 *   <li>corps <b>inchangé</b> : le tableau JSON des éléments de la page, si bien qu'un client d'avant #32, qui n'envoie
 *       rien et lit un tableau, reçoit la première page sans rien changer ;</li>
 *   <li>en-tête {@value #ENTETE_CURSEUR_SUIVANT} quand une page suit, absent sur la dernière : le client le renvoie tel
 *       quel dans {@value #CURSEUR} pour lire la suite. Exposé aux navigateurs par CORS.</li>
 * </ul>
 */
public final class PaginationHttp {

    /** En-tête de réponse : curseur de la page suivante, absent sur la dernière page. */
    public static final String ENTETE_CURSEUR_SUIVANT = "X-Curseur-Suivant";

    public static final String TAILLE = "taille";
    public static final String CURSEUR = "curseur";

    public static final String DESCRIPTION_TAILLE = "Nombre maximal d'éléments de la page : de 1 à " + Pagination.TAILLE_MAX
        + ", " + Pagination.TAILLE_PAR_DEFAUT + " par défaut. 400 PAGINATION_INVALIDE hors de ces bornes.";

    public static final String DESCRIPTION_CURSEUR = "Absent pour la première page ; pour la suivante, le jeton opaque de "
        + "l'en-tête " + ENTETE_CURSEUR_SUIVANT + " de la page précédente, tel quel. 400 PAGINATION_INVALIDE s'il est "
        + "illisible.";

    public static final String DESCRIPTION_ENTETE = "Curseur de la page suivante, à renvoyer tel quel dans le paramètre "
        + CURSEUR + " ; absent sur la dernière page.";

    private PaginationHttp() {
    }

    /** 200 : les éléments de la page dans le corps, le curseur de la suivante dans {@value #ENTETE_CURSEUR_SUIVANT}. */
    public static <T> ResponseEntity<List<T>> reponse(Tranche<T> tranche) {
        ResponseEntity.BodyBuilder ok = ResponseEntity.ok();
        tranche.curseurSuivant().ifPresent(suivant -> ok.header(ENTETE_CURSEUR_SUIVANT, suivant.ecrire()));
        return ok.body(tranche.elements());
    }

    /**
     * La page demandée à l'historique des messages, qui acceptait avant #32 {@code page} et {@code size} (le mobile envoie
     * toujours {@code page=0&size=50}). {@code size} reste un synonyme de {@value #TAILLE} ; {@code page} n'est plus
     * accepté qu'à 0, la première page : un numéro de page désignait un décalage, que le curseur remplace.
     *
     * @throws PaginationInvalideException pour une page autre que 0, deux tailles différentes, ou une pagination refusée
     */
    public static Pagination historique(Integer taille, String curseur, Integer page, Integer size) {
        if (page != null && page != 0) {
            throw PaginationInvalideException.pageObsolete();
        }
        if (taille != null && size != null && !taille.equals(size)) {
            throw PaginationInvalideException.taillesContradictoires();
        }
        return Pagination.de(taille != null ? taille : size, curseur);
    }
}
