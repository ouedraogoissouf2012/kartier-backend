package com.kartier.web.config;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.JsonMappingException;
import com.fasterxml.jackson.databind.deser.std.StdScalarDeserializer;
import com.fasterxml.jackson.databind.deser.std.StringDeserializer;
import com.fasterxml.jackson.databind.module.SimpleModule;
import org.springframework.stereotype.Component;

import java.io.IOException;

/**
 * Refuse le caractère nul (U+0000) dans tout texte d'un corps JSON (#28). PostgreSQL ne peut pas l'enregistrer dans une
 * colonne de texte (« invalid byte sequence for encoding UTF8: 0x00 ») : sans ce refus, un texte qui le contient passait
 * toutes les validations et provoquait une erreur interne (500) à l'écriture, quel que soit le champ (constaté pour les
 * devis en #54). Le refus a lieu à la lecture du corps, une seule fois pour tous les champs, présents et futurs : la
 * requête reçoit un 400 qui nomme le champ, sans jamais renvoyer sa valeur.
 *
 * <p>Seul ce caractère est refusé ici : c'est une contrainte du stockage. Les autres caractères de contrôle relèvent des
 * règles de chaque champ, dans le domaine (description d'un devis, textes d'un litige…).
 *
 * <p>Module Jackson : Spring Boot l'ajoute à l'{@code ObjectMapper} de l'application, qui lit les corps des requêtes.
 */
@Component
public class JsonSansCaractereNul extends SimpleModule {

    public JsonSansCaractereNul() {
        super(JsonSansCaractereNul.class.getSimpleName());
        addDeserializer(String.class, new TexteSansCaractereNul());
    }

    /** Lecture d'un texte par le désérialiseur standard de Jackson, puis refus du caractère nul. */
    static final class TexteSansCaractereNul extends StdScalarDeserializer<String> {

        TexteSansCaractereNul() {
            super(String.class);
        }

        @Override
        public String deserialize(JsonParser lecteur, DeserializationContext contexte) throws IOException {
            String texte = StringDeserializer.instance.deserialize(lecteur, contexte);
            if (texte != null && texte.indexOf('\u0000') >= 0) {
                throw new CaractereNulException(lecteur);
            }
            return texte;
        }
    }

    /**
     * Texte qui contient le caractère nul. Jackson ajoute le chemin du champ en remontant ({@link #getPath()}) ; le
     * gestionnaire d'erreurs le nomme dans la réponse.
     */
    public static final class CaractereNulException extends JsonMappingException {

        CaractereNulException(JsonParser lecteur) {
            super(lecteur, "Texte avec un caractère nul (U+0000)");
        }
    }
}
