package com.kartier.infrastructure.persistence.repository;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.Query;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Garde de structure des requêtes de page (#32, ADR 0013). Chaque liste a deux requêtes : la première page
 * ({@code findX}) et la page après une position ({@code findXApres}). Ce test fixe, pour chacune :
 * <ul>
 *   <li>un ordre <b>total</b> : la date, puis l'identifiant, dans le même sens ;</li>
 *   <li>la condition de position stricte, dans le sens de l'ordre ;</li>
 *   <li>la <b>borne redondante</b> {@code date <= :date} (ou {@code >=}) : sans elle, le résultat est le même mais
 *       PostgreSQL ne peut pas commencer la lecture de l'index à la position, et une page profonde relit toutes les lignes
 *       qui la précèdent (mesuré sur 100 000 messages : 49 999 lignes lues puis écartées, 19 ms, contre 8 pages et
 *       0,16 ms) ; aucun test de résultat ne verrait sa disparition ;</li>
 *   <li>une lecture bornée ({@link Limit}) ;</li>
 *   <li>le même ordre pour la première page, sans position.</li>
 * </ul>
 */
class RequetesDePageTest {

    private static final List<Class<?>> DEPOTS = List.of(DemandeJpaRepository.class, ConversationJpaRepository.class,
        MessageJpaRepository.class, NotificationJpaRepository.class, UserJpaRepository.class, DossierKycJpaRepository.class,
        LitigeJpaRepository.class, DevisJpaRepository.class);

    /** {@code a.date <= :date AND (a.date < :date OR (a.date = :date AND a.id < :id))}, ou les comparaisons inverses. */
    private static final Pattern POSITION = Pattern.compile(
        "(\\w+)\\.(\\w+) (<=|>=) :date AND \\(\\1\\.\\2 (<|>) :date OR \\(\\1\\.\\2 = :date AND \\1\\.(\\w+) (<|>) :id\\)\\)");

    static Stream<Method> pagesSuivantes() {
        return DEPOTS.stream().flatMap(depot -> Arrays.stream(depot.getDeclaredMethods()))
            .filter(methode -> methode.getName().endsWith("Apres"));
    }

    @Test
    @DisplayName("une requête de page suivante par liste paginée : 9 en tout")
    void recensement() {
        assertThat(pagesSuivantes().map(m -> m.getDeclaringClass().getSimpleName() + "." + m.getName()).toList())
            .containsExactlyInAnyOrder(
                "DemandeJpaRepository.findAvecNomsByClientIdApres", "DemandeJpaRepository.findAvecNomsByPrestataireIdApres",
                "ConversationJpaRepository.findAvecNomsByUserIdApres", "MessageJpaRepository.findAvecAuteurByConversationIdApres",
                "NotificationJpaRepository.findRecuesApres", "UserJpaRepository.findPlusRecentsApres",
                "DossierKycJpaRepository.findFileApres", "LitigeJpaRepository.findFileApres",
                "DevisJpaRepository.findHistoriqueApres");
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("pagesSuivantes")
    @DisplayName("page suivante : borne d'index, position stricte, ordre total dans le même sens, lecture bornée")
    void pageSuivante(Method methode) {
        String jpql = requete(methode);
        Matcher position = POSITION.matcher(jpql);

        assertThat(position.find()).as("condition de position avec borne redondante dans : %s", jpql).isTrue();
        String alias = position.group(1);
        String date = position.group(2);
        String id = position.group(5);
        boolean decroissant = position.group(3).equals("<=");
        String sens = decroissant ? "DESC" : "ASC";
        String strict = decroissant ? "<" : ">";
        assertThat(position.group(4)).as("date strictement après la position").isEqualTo(strict);
        assertThat(position.group(6)).as("identifiant strictement après la position").isEqualTo(strict);
        assertThat(jpql).as("ordre total, même sens que la position")
            .endsWith("ORDER BY " + alias + "." + date + " " + sens + ", " + alias + "." + id + " " + sens);
        assertThat(methode.getParameterTypes()).as("lecture bornée").contains(Limit.class);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("pagesSuivantes")
    @DisplayName("première page : même ordre, sans position, lecture bornée")
    void premierePage(Method suivante) throws NoSuchMethodException {
        String nom = suivante.getName().substring(0, suivante.getName().length() - "Apres".length());
        Method premiere = Arrays.stream(suivante.getDeclaringClass().getDeclaredMethods())
            .filter(m -> m.getName().equals(nom)).findFirst()
            .orElseThrow(() -> new NoSuchMethodException(suivante.getDeclaringClass().getSimpleName() + "." + nom));
        String jpqlSuivante = requete(suivante);

        assertThat(requete(premiere)).doesNotContain(":date").doesNotContain(":id")
            .endsWith(jpqlSuivante.substring(jpqlSuivante.lastIndexOf("ORDER BY")));
        assertThat(premiere.getParameterTypes()).contains(Limit.class);
    }

    private static String requete(Method methode) {
        Query query = methode.getAnnotation(Query.class);
        assertThat(query).as("%s porte sa requête", methode.getName()).isNotNull();
        return query.value().replaceAll("\\s+", " ").trim();
    }
}
