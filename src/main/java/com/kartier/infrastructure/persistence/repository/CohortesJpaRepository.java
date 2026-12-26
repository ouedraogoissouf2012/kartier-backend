package com.kartier.infrastructure.persistence.repository;

import com.kartier.infrastructure.persistence.entity.UserEntity;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

/**
 * Effectifs des cohortes (#17), en <b>une requête</b> : un seul instantané de la base, quel que soit le nombre d'inscrits
 * et d'interactions.
 *
 * <p>Inscrits : {@code users} de [{@code debut}, {@code fin}[ dont le rôle est dans {@code roles}, regroupés par mois
 * civil d'inscription et par rôle. Actifs à un jalon : inscrits qui ont au moins une ligne de la vue
 * {@code activites_utilisateurs} (V24) entre inscription + début (inclus) et inscription + fin (exclue) de sa fenêtre,
 * en jours. Les fenêtres sont contiguës (règle du domaine) : celle de J30 commence la période lue, celle de J90 la finit.
 * Une ligne par mois et par rôle qui a des inscrits. Aucun identifiant d'utilisateur ne sort de la base.
 *
 * <p>Écriture en jointure, avec des bornes de dates <b>constantes</b> (début de la plage + début de J30, fin de la plage
 * + fin de J90), redondantes avec celles de chaque inscrit mais poussées par PostgreSQL dans chaque branche de la vue :
 * il ne lit que les interactions de la période, une fois, et les joint par hachage aux inscrits. Interroger les index de
 * chaque branche pour chaque inscrit coûtait de 60 à 100 fois plus de pages (ADR 0006). Les bornes sont typées
 * ({@code CAST … AS timestamp}) : envoyé sans type par le pilote, {@code :debut + interval} serait lu comme une somme
 * d'intervalles.
 */
public interface CohortesJpaRepository extends Repository<UserEntity, UUID> {

    @Query(value = """
        WITH inscrits AS NOT MATERIALIZED (
            SELECT u.id, u.role, u.created_at
              FROM users u
             WHERE u.role IN (:roles)
               AND u.created_at >= :debut
               AND u.created_at <  :fin
        ),
        actifs AS (
            SELECT i.id,
                   bool_or(a.le >= i.created_at + make_interval(days => :debutJ30)
                           AND a.le < i.created_at + make_interval(days => :finJ30)) AS j30,
                   bool_or(a.le >= i.created_at + make_interval(days => :debutJ60)
                           AND a.le < i.created_at + make_interval(days => :finJ60)) AS j60,
                   bool_or(a.le >= i.created_at + make_interval(days => :debutJ90)
                           AND a.le < i.created_at + make_interval(days => :finJ90)) AS j90
              FROM inscrits i
              JOIN activites_utilisateurs a ON a.utilisateur_id = i.id
             WHERE a.le >= i.created_at + make_interval(days => :debutJ30)
               AND a.le <  i.created_at + make_interval(days => :finJ90)
               AND a.le >= CAST(:debut AS timestamp) + make_interval(days => :debutJ30)
               AND a.le <  CAST(:fin AS timestamp) + make_interval(days => :finJ90)
             GROUP BY i.id
        )
        SELECT CAST(extract(YEAR FROM i.created_at) AS integer)  AS annee,
               CAST(extract(MONTH FROM i.created_at) AS integer) AS mois,
               i.role                                            AS role,
               count(*)                                          AS inscrits,
               count(*) FILTER (WHERE x.j30)                     AS actifsJ30,
               count(*) FILTER (WHERE x.j60)                     AS actifsJ60,
               count(*) FILTER (WHERE x.j90)                     AS actifsJ90
          FROM inscrits i
          LEFT JOIN actifs x ON x.id = i.id
         GROUP BY 1, 2, 3
        """, nativeQuery = true)
    List<LigneCohorte> releverInscritsEntre(@Param("debut") LocalDateTime debut,
                                            @Param("fin") LocalDateTime fin,
                                            @Param("roles") Collection<String> roles,
                                            @Param("debutJ30") int debutJ30, @Param("finJ30") int finJ30,
                                            @Param("debutJ60") int debutJ60, @Param("finJ60") int finJ60,
                                            @Param("debutJ90") int debutJ90, @Param("finJ90") int finJ90);

    /** Ligne de {@link #releverInscritsEntre} : un mois d'inscription et un rôle. */
    interface LigneCohorte {
        Integer getAnnee();

        Integer getMois();

        String getRole();

        Long getInscrits();

        Long getActifsJ30();

        Long getActifsJ60();

        Long getActifsJ90();
    }
}
