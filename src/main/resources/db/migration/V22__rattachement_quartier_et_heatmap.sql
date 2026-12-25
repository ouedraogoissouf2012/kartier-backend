-- #15 (heatmap des demandes) et #14 (surge pricing) : une seule définition du rattachement d'une demande à un
-- quartier, utilisée par les deux requêtes, pour que la carte et le surge ne divergent jamais (ADR 0003 et 0004).

-- Distance de deux points, en kilomètres : formule de haversine sur une sphère de 6 371 km (12742 = 2 × 6371). C'est
-- l'expression de la requête du surge avant V22, opération pour opération, donc aux mêmes arrondis près.
-- least(1, …) garde l'argument de asin dans son domaine malgré les erreurs d'arrondi (PostgreSQL refuse
-- asin(1.0000000000000002)). Fonction SQL IMMUTABLE d'une seule expression, sans STRICT ni SET : PostgreSQL la remplace
-- par son expression dans la requête appelante (« inlining »), sans coût d'appel.
CREATE FUNCTION distance_km(latitude_1 DOUBLE PRECISION, longitude_1 DOUBLE PRECISION,
                            latitude_2 DOUBLE PRECISION, longitude_2 DOUBLE PRECISION)
    RETURNS DOUBLE PRECISION
    LANGUAGE sql
    IMMUTABLE
    PARALLEL SAFE
AS $$
    SELECT 12742 * asin(least(1.0, sqrt(
               power(sin(radians(latitude_2 - latitude_1) / 2), 2)
               + cos(radians(latitude_1)) * cos(radians(latitude_2))
               * power(sin(radians(longitude_2 - longitude_1) / 2), 2))))
$$;

-- Quartier de rattachement d'un point (ADR 0003) : la zone d'un quartier est le cercle de centre (latitude, longitude)
-- et de rayon rayon_km, bord inclus. Parmi les quartiers dont la zone contient le point, celui dont le centre est le
-- plus proche ; à égalité de distance, le plus petit identifiant (ordre des UUID de PostgreSQL). Aucune ligne si aucune
-- zone ne contient le point, ou s'il lui manque une coordonnée. S'appelle ainsi :
--     (SELECT r.quartier_id FROM quartier_de_rattachement(d.latitude, d.longitude) r)
--
-- Performance (mesurée sur 300 quartiers et 100 000 demandes, ADR 0004) :
--   * fonction ensembliste SQL, STABLE, ni STRICT ni SET : PostgreSQL l'insère dans la requête appelante (« inlining »)
--     au lieu de l'exécuter ligne à ligne ;
--   * bande de latitude : une distance sur la sphère est au moins R × |Δlatitude|, donc une zone ne contient le point
--     que si son centre est à moins de max(rayon_km) / 111,19 degrés de latitude (111,19 km = 6371 × π / 180, un degré
--     de latitude). Diviser par 111 élargit un peu la bande, jamais ne la rétrécit, malgré les arrondis : c'est une
--     condition nécessaire, pas une règle de plus. Elle est servie par idx_quartiers_par_latitude (ci-dessous), qui
--     porte aussi les autres colonnes lues (parcours d'index seul). Pas de bande de longitude : elle devrait traiter
--     l'antiméridien et les pôles, où la formule de haversine, elle, n'a pas de cas particulier.
-- Les paramètres ne portent pas le nom d'une colonne de quartiers : dans une fonction SQL, la colonne l'emporterait.
CREATE FUNCTION quartier_de_rattachement(latitude_point DOUBLE PRECISION, longitude_point DOUBLE PRECISION)
    RETURNS TABLE (quartier_id UUID)
    LANGUAGE sql
    STABLE
    PARALLEL SAFE
AS $$
    SELECT q.id
      FROM quartiers q
      CROSS JOIN LATERAL (SELECT distance_km(latitude_point, longitude_point, q.latitude, q.longitude) AS km) ici
     WHERE q.latitude BETWEEN latitude_point - (SELECT max(rayon_km) FROM quartiers) / 111.0
                          AND latitude_point + (SELECT max(rayon_km) FROM quartiers) / 111.0
       AND ici.km <= q.rayon_km
     ORDER BY ici.km, q.id
     LIMIT 1
$$;

CREATE INDEX idx_quartiers_par_latitude ON quartiers (latitude) INCLUDE (longitude, rayon_km, id);

-- Heatmap (#15) : les demandes d'une fenêtre glissante de 7, 30 ou 90 jours, tous statuts. L'index partiel de V21 ne
-- contient que les demandes ouvertes ; sans celui-ci, chaque calcul lirait toute la table, qui ne fait que grandir.
-- Création non concurrente, comme les index précédents : elle bloque brièvement les écritures sur demandes.
CREATE INDEX idx_demandes_par_date ON demandes (created_at);

-- Heatmap (#15) : les notes révélées dans la fenêtre. idx_evaluations_evalue_revelation (V14) commence par evalue_id
-- et ne sert pas une lecture par date seule.
CREATE INDEX idx_evaluations_par_revelation ON evaluations (revealed_at);
