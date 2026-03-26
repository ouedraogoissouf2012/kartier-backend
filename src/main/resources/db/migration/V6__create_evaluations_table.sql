CREATE TABLE evaluations (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    demande_id      UUID REFERENCES demandes(id) ON DELETE SET NULL,
    evaluateur_id   UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    evalue_id       UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    note            SMALLINT NOT NULL CHECK (note BETWEEN 1 AND 5),
    commentaire     VARCHAR(500),
    created_at      TIMESTAMP NOT NULL DEFAULT NOW(),
    UNIQUE (evaluateur_id, evalue_id, demande_id)
);

CREATE INDEX idx_evaluations_evalue     ON evaluations(evalue_id);
CREATE INDEX idx_evaluations_evaluateur ON evaluations(evaluateur_id);

-- Vue agrégée de la note moyenne par prestataire
CREATE VIEW stats_prestataires AS
SELECT
    evalue_id AS user_id,
    COUNT(*)           AS nb_evaluations,
    ROUND(AVG(note), 1) AS note_moyenne
FROM evaluations
GROUP BY evalue_id;
