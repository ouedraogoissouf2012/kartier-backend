package com.kartier.domain.model.pagination;

import com.kartier.domain.exception.PaginationInvalideException;

import java.nio.charset.StandardCharsets;
import java.time.DateTimeException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Base64;
import java.util.Objects;
import java.util.UUID;

/**
 * Position dans une liste triée par date puis par identifiant (#32, ADR 0013) : la clé de tri complète du dernier élément
 * d'une page. La page suivante reprend <b>strictement après</b> cette position : un élément ajouté ou retiré entre deux
 * lectures ne décale rien, ni doublon ni oubli (ce que ferait un décalage {@code OFFSET}). L'identifiant départage les
 * éléments de même date ; il est comparé par la base, dans son ordre à elle.
 *
 * <p>Le client reçoit un jeton opaque ({@link #ecrire}) : base64url sans remplissage de {@code 1|<date>|<identifiant>}, où
 * {@code 1} est la version du format, la date est écrite en ISO-8601 local (sans fuseau, comme les colonnes
 * {@code TIMESTAMP} du schéma) et l'identifiant sous sa forme canonique. Le jeton n'est ni chiffré ni signé : il ne donne
 * accès à rien de plus que la liste à laquelle il s'applique, filtrée par ailleurs selon l'appelant ; le forger revient à
 * choisir où commence sa propre lecture. {@link #lire} ne fait donc confiance à rien : tout jeton qu'il n'aurait pas pu
 * écrire est refusé (400), y compris une date qu'aucune colonne {@code TIMESTAMP} ne peut comparer (la base répondrait par
 * une erreur interne).
 */
public record Curseur(LocalDateTime date, UUID id) {

    /** Version du format du jeton ; une autre version sera lue par une autre branche de {@link #lire}. */
    private static final String VERSION = "1";

    private static final String SEPARATEUR = "|";

    /** Écriture et lecture de la date : les secondes toujours écrites, la fraction seulement si elle n'est pas nulle. */
    private static final DateTimeFormatter FORMAT_DATE = DateTimeFormatter.ISO_LOCAL_DATE_TIME;

    /** Années acceptées à la lecture : celles qu'écrit le serveur, et que PostgreSQL compare sans erreur. */
    private static final int PREMIERE_ANNEE = 1;
    private static final int DERNIERE_ANNEE = 9999;

    public Curseur {
        Objects.requireNonNull(date, "date");
        Objects.requireNonNull(id, "id");
    }

    /** Le jeton remis au client, à renvoyer tel quel pour lire la page suivante. */
    public String ecrire() {
        String position = VERSION + SEPARATEUR + FORMAT_DATE.format(date) + SEPARATEUR + id;
        return Base64.getUrlEncoder().withoutPadding().encodeToString(position.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * La position écrite dans {@code jeton} par {@link #ecrire}.
     *
     * @throws PaginationInvalideException pour tout jeton que {@link #ecrire} n'aurait pas pu écrire ; le message ne
     *                                     renvoie pas le jeton reçu
     */
    public static Curseur lire(String jeton) {
        Objects.requireNonNull(jeton, "jeton");
        String[] parties = decoder(jeton).split("\\" + SEPARATEUR, -1);
        if (parties.length != 3 || !VERSION.equals(parties[0])) {
            throw PaginationInvalideException.curseur();
        }
        return new Curseur(lireDate(parties[1]), lireIdentifiant(parties[2]));
    }

    private static String decoder(String jeton) {
        try {
            return new String(Base64.getUrlDecoder().decode(jeton), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException pasDuBase64) {
            throw PaginationInvalideException.curseur();
        }
    }

    private static LocalDateTime lireDate(String texte) {
        LocalDateTime date;
        try {
            date = LocalDateTime.parse(texte, FORMAT_DATE);
        } catch (DateTimeException illisible) {
            throw PaginationInvalideException.curseur();
        }
        if (date.getYear() < PREMIERE_ANNEE || date.getYear() > DERNIERE_ANNEE) {
            throw PaginationInvalideException.curseur();
        }
        return date;
    }

    /** Seulement la forme canonique (minuscules, 8-4-4-4-12) : {@link UUID#fromString} en accepte d'autres. */
    private static UUID lireIdentifiant(String texte) {
        UUID id;
        try {
            id = UUID.fromString(texte);
        } catch (IllegalArgumentException illisible) {
            throw PaginationInvalideException.curseur();
        }
        if (!id.toString().equals(texte)) {
            throw PaginationInvalideException.curseur();
        }
        return id;
    }
}
