-- #7 : revue en double aveugle. #25 : une évaluation n'existe que sur une demande TERMINEE, donnée par l'un de ses
-- deux participants à l'autre, une seule fois.
--
-- Règles portées par le domaine (RevueDemande) et garanties ici par la base :
--   * toute évaluation appartient à une demande (demande_id NOT NULL) ;
--   * une seule évaluation par participant et par demande (uk_evaluations_demande_evaluateur) ;
--   * personne ne s'évalue soi-même (ck_evaluations_pas_soi_meme) ;
--   * revealed_at : instant à partir duquel la note est visible de l'autre partie, du profil public et du Trust
--     Score. Il est fixé par l'application à la soumission (clôture de la demande + 72 h), puis avancé à l'instant
--     de la seconde note si l'autre partie note avant. Une lecture compare revealed_at à l'heure de lecture : aucune
--     tâche planifiée n'est nécessaire pour révéler une note à l'échéance.
--
-- Les évaluations existantes qui violent ces règles (écrites sans contrôle avant #25 : sans demande, sur une demande
-- non terminée, par un tiers, à la mauvaise personne) ne sont pas détruites : elles sont déplacées dans
-- evaluations_archivees avec leur motif, et ne comptent plus nulle part. Aucun doublon ne peut subsister ensuite :
-- une évaluation conservée vise l'autre participant, et l'ancienne unicité (evaluateur_id, evalue_id, demande_id)
-- interdisait déjà deux évaluations du même participant à la même personne sur la même demande.

-- 1. Archive des évaluations écartées ----------------------------------------------------------------------------
CREATE TABLE evaluations_archivees (
    id              UUID PRIMARY KEY,
    -- Sans clé étrangère : l'archive garde la trace même d'une demande disparue.
    demande_id      UUID,
    -- Donnée personnelle : supprimée avec le compte, comme dans evaluations.
    evaluateur_id   UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    evalue_id       UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    note            SMALLINT NOT NULL,
    commentaire     VARCHAR(500),
    created_at      TIMESTAMP NOT NULL,
    motif           VARCHAR(30) NOT NULL,
    archivee_le     TIMESTAMP NOT NULL DEFAULT LOCALTIMESTAMP,
    CONSTRAINT ck_evaluations_archivees_motif CHECK (motif IN (
        'SANS_DEMANDE', 'DEMANDE_NON_TERMINEE', 'EVALUATEUR_NON_PARTICIPANT', 'EVALUE_NON_AUTRE_PARTIE'))
);

COMMENT ON TABLE evaluations_archivees IS
    'Évaluations antérieures à #25 écartées par V14 (motif) : conservées pour audit, exclues du profil et du Trust Score.';

-- 2. Évaluations qui ne respectent pas les règles de #25 ----------------------------------------------------------
WITH classement AS (
    SELECT e.id,
           CASE
               WHEN e.demande_id IS NULL THEN 'SANS_DEMANDE'
               WHEN d.statut <> 'TERMINEE' THEN 'DEMANDE_NON_TERMINEE'
               WHEN e.evaluateur_id IS DISTINCT FROM d.client_id
                    AND e.evaluateur_id IS DISTINCT FROM d.prestataire_id THEN 'EVALUATEUR_NON_PARTICIPANT'
               -- L'évalué est l'autre participant ; une demande dont le client est aussi le prestataire n'en a pas.
               WHEN e.evalue_id = e.evaluateur_id
                    OR e.evalue_id IS DISTINCT FROM
                       CASE WHEN e.evaluateur_id = d.client_id THEN d.prestataire_id ELSE d.client_id END
                   THEN 'EVALUE_NON_AUTRE_PARTIE'
           END AS motif
    FROM evaluations e
    LEFT JOIN demandes d ON d.id = e.demande_id
),
deplacees AS (
    DELETE FROM evaluations e
    USING classement c
    WHERE e.id = c.id AND c.motif IS NOT NULL
    RETURNING e.id, e.demande_id, e.evaluateur_id, e.evalue_id, e.note, e.commentaire, e.created_at, c.motif
)
INSERT INTO evaluations_archivees (id, demande_id, evaluateur_id, evalue_id, note, commentaire, created_at, motif)
SELECT id, demande_id, evaluateur_id, evalue_id, note, commentaire, created_at, motif
FROM deplacees;

-- 3. Date de révélation des évaluations conservées ----------------------------------------------------------------
-- Même règle que l'application : à la seconde note si elle précède l'échéance (clôture + 72 h), sinon à l'échéance ;
-- jamais avant la note elle-même (une note ancienne, donnée hors délai, est révélée dès sa date).
ALTER TABLE evaluations ADD COLUMN revealed_at TIMESTAMP;

UPDATE evaluations e
SET revealed_at = (
    SELECT GREATEST(
               e.created_at,
               CASE
                   WHEN autre.id IS NULL THEN d.updated_at + INTERVAL '72 hours'
                   ELSE LEAST(GREATEST(e.created_at, autre.created_at), d.updated_at + INTERVAL '72 hours')
               END)
    FROM demandes d
    LEFT JOIN evaluations autre ON autre.demande_id = d.id AND autre.evaluateur_id <> e.evaluateur_id
    WHERE d.id = e.demande_id
);

ALTER TABLE evaluations ALTER COLUMN revealed_at SET NOT NULL;

COMMENT ON COLUMN evaluations.revealed_at IS
    'Instant à partir duquel la note est visible de l''autre partie, du profil et du Trust Score (#7) : seconde note de la demande, ou au plus tard clôture + 72 h.';

-- 4. Contraintes --------------------------------------------------------------------------------------------------
ALTER TABLE evaluations ALTER COLUMN demande_id SET NOT NULL;

-- NO ACTION (contrôle en fin d'instruction) plutôt que SET NULL, devenu impossible : une demande qui porte des
-- évaluations ne se supprime pas seule, ce qui empêcherait d'effacer un avis gênant en supprimant sa demande ; la
-- suppression d'un compte emporte ses évaluations (CASCADE sur evaluateur_id et evalue_id) dans la même instruction.
ALTER TABLE evaluations DROP CONSTRAINT evaluations_demande_id_fkey;
ALTER TABLE evaluations
    ADD CONSTRAINT fk_evaluations_demande FOREIGN KEY (demande_id) REFERENCES demandes(id) ON DELETE NO ACTION;

-- L'ancienne unicité (evaluateur_id, evalue_id, demande_id) laissait passer les doublons à demande_id NULL.
ALTER TABLE evaluations DROP CONSTRAINT evaluations_evaluateur_id_evalue_id_demande_id_key;
ALTER TABLE evaluations
    ADD CONSTRAINT uk_evaluations_demande_evaluateur UNIQUE (demande_id, evaluateur_id);

ALTER TABLE evaluations
    ADD CONSTRAINT ck_evaluations_pas_soi_meme CHECK (evaluateur_id <> evalue_id);

-- 5. Index des lectures du profil et du Trust Score : évaluations reçues et révélées --------------------------------
DROP INDEX idx_evaluations_evalue;
CREATE INDEX idx_evaluations_evalue_revelation ON evaluations (evalue_id, revealed_at);

-- 6. Vue agrégée (V6) : elle ne compte plus que les notes révélées ------------------------------------------------
-- LOCALTIMESTAMP : heure locale de la session, comparable à revealed_at si la base et l'application partagent le
-- même fuseau (comme pour toutes les dates de ce schéma, en TIMESTAMP sans fuseau).
CREATE OR REPLACE VIEW stats_prestataires AS
SELECT
    evalue_id AS user_id,
    COUNT(*)           AS nb_evaluations,
    ROUND(AVG(note), 1) AS note_moyenne
FROM evaluations
WHERE revealed_at <= LOCALTIMESTAMP
GROUP BY evalue_id;

-- 7. Bilan dans le journal de migration ---------------------------------------------------------------------------
DO $$
DECLARE
    ligne RECORD;
BEGIN
    FOR ligne IN SELECT motif, count(*) AS nombre FROM evaluations_archivees GROUP BY motif ORDER BY motif LOOP
        RAISE NOTICE 'V14 : % évaluation(s) archivée(s), motif %', ligne.nombre, ligne.motif;
    END LOOP;
END $$;
