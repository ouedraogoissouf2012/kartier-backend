-- #33 : coordonnées, rayon et tarif (ADR 0014). Le domaine juge chaque valeur (GeoLocation, Tarif) ; la base garde les
-- mêmes règles, en défense en profondeur, contre toute écriture qui ne passerait pas par lui (script, correction à la
-- main). Le rayon de recherche n'est jamais enregistré : il n'a pas de contrainte ici.
--
-- Les lignes déjà en base qui violent ces règles (écrites sans contrôle avant #33) ne font pas échouer la migration :
-- elles sont corrigées, et chaque valeur d'origine est conservée dans une archive, avec son motif.
--   * Tarif d'un service : hors de [1, 10 000 000] (nul, négatif, au-delà, NaN), le service n'a plus de tarif (prix à
--     discuter) ; dans les bornes mais avec des centimes, il est arrondi au franc (le franc CFA n'a pas de subdivision).
--     La colonne devient BIGINT, en francs entiers, comme les montants des devis (V13) et des séquestres (V23).
--   * Position d'une demande : une coordonnée seule, non finie (NaN, ±Infinity) ou hors bornes ne désigne aucun point :
--     la demande n'a plus de position. La heatmap la comptait déjà « non localisée » ou hors carte ; une valeur non finie
--     faisait échouer le surge pricing pendant 24 h (sin(±Infinity) : « input is out of range », mesuré).
--   * Quartiers : référentiel écrit à la main (aucune API ne le modifie) ; une ligne invalide ne se corrige pas sans
--     décision humaine. Les contraintes sont posées NOT VALID (toute écriture nouvelle est contrôlée), puis validées s'il
--     n'existe aucune ligne invalide ; sinon un avertissement les compte, à corriger avant de les valider à la main.

-- 1. Archives des valeurs corrigées --------------------------------------------------------------------------------
CREATE TABLE services_tarifs_corriges (
    service_id      UUID PRIMARY KEY REFERENCES services_offerts(id) ON DELETE CASCADE,
    tarif_origine   NUMERIC(10, 2) NOT NULL,
    -- NULL : le service n'a plus de tarif (prix à discuter).
    tarif_corrige   BIGINT,
    motif           VARCHAR(30) NOT NULL,
    corrige_le      TIMESTAMP NOT NULL DEFAULT LOCALTIMESTAMP,
    CONSTRAINT ck_services_tarifs_corriges_motif CHECK (motif IN ('HORS_BORNES', 'DECIMALES_ARRONDIES')),
    CONSTRAINT ck_services_tarifs_corriges_resultat CHECK ((motif = 'HORS_BORNES') = (tarif_corrige IS NULL))
);

COMMENT ON TABLE services_tarifs_corriges IS
    'Tarifs antérieurs à #33 corrigés par V27 (motif) : valeur d''origine conservée pour audit.';

CREATE TABLE demandes_positions_ecartees (
    -- Donnée personnelle (position d'un client) : supprimée avec la demande.
    demande_id      UUID PRIMARY KEY REFERENCES demandes(id) ON DELETE CASCADE,
    latitude        DOUBLE PRECISION,
    longitude       DOUBLE PRECISION,
    motif           VARCHAR(30) NOT NULL,
    ecartee_le      TIMESTAMP NOT NULL DEFAULT LOCALTIMESTAMP,
    CONSTRAINT ck_demandes_positions_ecartees_motif CHECK (motif IN ('COORDONNEE_SEULE', 'NON_FINIE', 'HORS_BORNES'))
);

COMMENT ON TABLE demandes_positions_ecartees IS
    'Positions de demandes antérieures à #33 écartées par V27 (motif) : la demande n''a plus de position.';

-- 2. Tarifs des services --------------------------------------------------------------------------------------------
-- Bornes jugées sur la valeur d'origine : 0,5 FCFA n'est pas « 1 FCFA arrondi », c'est une saisie sans prix.
-- NaN (possible en NUMERIC) échoue à BETWEEN : il est hors bornes.
WITH classement AS (
    SELECT id,
           tarif AS origine,
           CASE WHEN tarif BETWEEN 1 AND 10000000 THEN round(tarif) END AS corrige
      FROM services_offerts
     WHERE tarif IS NOT NULL
       AND (tarif NOT BETWEEN 1 AND 10000000 OR tarif <> round(tarif))
),
corriges AS (
    UPDATE services_offerts s
       SET tarif = c.corrige
      FROM classement c
     WHERE s.id = c.id
    RETURNING s.id, c.origine, c.corrige
)
INSERT INTO services_tarifs_corriges (service_id, tarif_origine, tarif_corrige, motif)
SELECT id, origine, corrige, CASE WHEN corrige IS NULL THEN 'HORS_BORNES' ELSE 'DECIMALES_ARRONDIES' END
  FROM corriges;

ALTER TABLE services_offerts ALTER COLUMN tarif TYPE BIGINT USING tarif::BIGINT;

-- Mêmes bornes que Tarif.MIN_XOF et Tarif.MAX_XOF (MigrationV27IT le vérifie) : une ligne relue est toujours un tarif
-- valide. Changer ces bornes dans le domaine demande une migration.
ALTER TABLE services_offerts
    ADD CONSTRAINT ck_services_offerts_tarif CHECK (tarif BETWEEN 1 AND 10000000);

COMMENT ON COLUMN services_offerts.tarif IS
    'Tarif en francs CFA entiers, de 1 à 10 000 000 (Tarif, #33) ; NULL : prix à discuter.';

-- 3. Positions des demandes -----------------------------------------------------------------------------------------
-- En DOUBLE PRECISION, PostgreSQL ordonne NaN au-dessus de tout nombre : NaN et ±Infinity échouent aussi à BETWEEN.
WITH classement AS (
    SELECT id,
           latitude,
           longitude,
           CASE
               WHEN (latitude IS NULL) <> (longitude IS NULL) THEN 'COORDONNEE_SEULE'
               WHEN latitude IN ('NaN', 'Infinity', '-Infinity')
                    OR longitude IN ('NaN', 'Infinity', '-Infinity') THEN 'NON_FINIE'
               WHEN latitude NOT BETWEEN -90 AND 90 OR longitude NOT BETWEEN -180 AND 180 THEN 'HORS_BORNES'
           END AS motif
      FROM demandes
     WHERE latitude IS NOT NULL OR longitude IS NOT NULL
),
ecartees AS (
    UPDATE demandes d
       SET latitude = NULL,
           longitude = NULL
      FROM classement c
     WHERE d.id = c.id
       AND c.motif IS NOT NULL
    RETURNING d.id, c.latitude, c.longitude, c.motif
)
INSERT INTO demandes_positions_ecartees (demande_id, latitude, longitude, motif)
SELECT id, latitude, longitude, motif
  FROM ecartees;

-- Une contrainte CHECK dont l'expression vaut NULL est satisfaite : une demande sans position passe les bornes, et la
-- première contrainte interdit une coordonnée seule.
ALTER TABLE demandes
    ADD CONSTRAINT ck_demandes_position_complete CHECK ((latitude IS NULL) = (longitude IS NULL)),
    ADD CONSTRAINT ck_demandes_latitude CHECK (latitude BETWEEN -90 AND 90),
    ADD CONSTRAINT ck_demandes_longitude CHECK (longitude BETWEEN -180 AND 180);

-- 4. Quartiers ------------------------------------------------------------------------------------------------------
-- Rayon : celui de QuartierCarte, fini et positif ou nul (NaN >= 0 est vrai en PostgreSQL, mais NaN < 'Infinity' est
-- faux : NaN est refusé).
ALTER TABLE quartiers
    ADD CONSTRAINT ck_quartiers_latitude CHECK (latitude BETWEEN -90 AND 90) NOT VALID,
    ADD CONSTRAINT ck_quartiers_longitude CHECK (longitude BETWEEN -180 AND 180) NOT VALID,
    ADD CONSTRAINT ck_quartiers_rayon CHECK (rayon_km >= 0 AND rayon_km < 'Infinity') NOT VALID;

DO $$
DECLARE
    invalides BIGINT;
BEGIN
    SELECT count(*) INTO invalides
      FROM quartiers
     WHERE NOT (latitude BETWEEN -90 AND 90
                AND longitude BETWEEN -180 AND 180
                AND rayon_km >= 0 AND rayon_km < 'Infinity');
    IF invalides = 0 THEN
        ALTER TABLE quartiers VALIDATE CONSTRAINT ck_quartiers_latitude;
        ALTER TABLE quartiers VALIDATE CONSTRAINT ck_quartiers_longitude;
        ALTER TABLE quartiers VALIDATE CONSTRAINT ck_quartiers_rayon;
    ELSE
        RAISE WARNING 'V27 : % quartier(s) aux coordonnées ou au rayon invalides ; contraintes ck_quartiers_* posées sans validation (NOT VALID). Corriger ces lignes, puis ALTER TABLE quartiers VALIDATE CONSTRAINT pour chacune.', invalides;
    END IF;
END $$;

-- 5. Bilan dans le journal de migration -----------------------------------------------------------------------------
DO $$
DECLARE
    ligne RECORD;
BEGIN
    FOR ligne IN SELECT motif, count(*) AS nombre FROM services_tarifs_corriges GROUP BY motif ORDER BY motif LOOP
        RAISE NOTICE 'V27 : % tarif(s) corrigé(s), motif %', ligne.nombre, ligne.motif;
    END LOOP;
    FOR ligne IN SELECT motif, count(*) AS nombre FROM demandes_positions_ecartees GROUP BY motif ORDER BY motif LOOP
        RAISE NOTICE 'V27 : % position(s) de demande écartée(s), motif %', ligne.nombre, ligne.motif;
    END LOOP;
END $$;
