-- #9 : litiges entre le client et le prestataire d'une demande, en trois paliers : signalement (OPEN), médiation
-- (MEDIATION), arbitrage (ARBITRATION) ; puis tranchés par un administrateur (RESOLVED) ou retirés par leur auteur
-- au stade du signalement (CLOSED). Nom de la table imposé par l'issue ; colonnes en français, comme le reste du schéma.
--
-- Les règles sont portées par le domaine (Litige, StatutLitige, DecisionLitige) ; la base refuse en plus tout litige
-- incohérent, même écrit sans passer par lui. Les dates viennent de l'horloge de l'application, pas de NOW() : la
-- réponse HTTP et la ligne relue portent la même valeur. Les bornes de longueur minimale et les délais restent des
-- règles du domaine : les changer ne demandera pas de migration.
--
-- Point d'appui de l'escrow (#5) : un litige OPEN, MEDIATION ou ARBITRATION bloque les fonds de sa demande ; un litige
-- RESOLVED impose la répartition de sa décision (SituationLitigieuse).
CREATE TABLE disputes (
    id                         UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    -- RESTRICT : un litige est une pièce du dossier. Une demande ou un compte qui en porte ne se supprime pas en
    -- silence (anonymiser plutôt que supprimer), comme pour les devis.
    demande_id                 UUID NOT NULL REFERENCES demandes(id) ON DELETE RESTRICT,
    auteur_id                  UUID NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    -- Rôle de l'auteur dans la demande ; la partie mise en cause est l'autre participant.
    role_auteur                VARCHAR(20) NOT NULL,
    motif                      VARCHAR(30) NOT NULL,
    description                VARCHAR(1000) NOT NULL,
    statut                     VARCHAR(20) NOT NULL,
    ouvert_le                  TIMESTAMP NOT NULL,
    -- Chaque palier franchi garde sa date et la partie qui l'a demandé (AUTEUR ou DEFENDEUR).
    mediation_le               TIMESTAMP,
    mediation_demandee_par     VARCHAR(20),
    arbitrage_le               TIMESTAMP,
    arbitrage_demande_par      VARCHAR(20),
    -- Date de la décision (RESOLVED) ou du retrait (CLOSED).
    clos_le                    TIMESTAMP,
    -- Décision : donnée d'entrée de l'escrow (#5) et du Trust Score.
    en_faveur_de               VARCHAR(20),
    part_prestataire_pourcent  SMALLINT,
    motivation                 VARCHAR(2000),
    decide_par                 UUID REFERENCES users(id) ON DELETE RESTRICT,

    CONSTRAINT ck_disputes_statut CHECK (statut IN ('OPEN', 'MEDIATION', 'ARBITRATION', 'RESOLVED', 'CLOSED')),
    CONSTRAINT ck_disputes_role_auteur CHECK (role_auteur IN ('CLIENT', 'PRESTATAIRE')),
    -- Aligné sur MotifLitige.
    CONSTRAINT ck_disputes_motif CHECK (motif IN ('PRESTATION_NON_REALISEE', 'PRESTATION_NON_CONFORME', 'NON_PAIEMENT',
        'RETARD_OU_ABSENCE', 'DESACCORD_SUR_LE_PRIX', 'COMPORTEMENT', 'AUTRE')),
    -- Seules les parties escaladent ; un palier franchi a sa date et son demandeur, et lui seul.
    CONSTRAINT ck_disputes_demandeurs CHECK (mediation_demandee_par IN ('AUTEUR', 'DEFENDEUR')
                                             AND arbitrage_demande_par IN ('AUTEUR', 'DEFENDEUR')),
    CONSTRAINT ck_disputes_mediation CHECK ((mediation_le IS NULL) = (mediation_demandee_par IS NULL)),
    CONSTRAINT ck_disputes_arbitrage CHECK ((arbitrage_le IS NULL) = (arbitrage_demande_par IS NULL)),
    -- Paliers franchis selon le statut (StatutLitige) : aucune décision sans médiation préalable, aucun retrait une
    -- fois le médiateur saisi.
    CONSTRAINT ck_disputes_etapes CHECK (CASE statut
        WHEN 'OPEN'        THEN mediation_le IS NULL     AND arbitrage_le IS NULL     AND clos_le IS NULL
        WHEN 'MEDIATION'   THEN mediation_le IS NOT NULL AND arbitrage_le IS NULL     AND clos_le IS NULL
        WHEN 'ARBITRATION' THEN mediation_le IS NOT NULL AND arbitrage_le IS NOT NULL AND clos_le IS NULL
        WHEN 'RESOLVED'    THEN mediation_le IS NOT NULL                              AND clos_le IS NOT NULL
        WHEN 'CLOSED'      THEN mediation_le IS NULL     AND arbitrage_le IS NULL     AND clos_le IS NOT NULL
    END),
    CONSTRAINT ck_disputes_chronologie CHECK (
        (mediation_le IS NULL OR mediation_le >= ouvert_le)
        AND (arbitrage_le IS NULL OR arbitrage_le >= mediation_le)
        AND (clos_le IS NULL OR clos_le >= COALESCE(arbitrage_le, mediation_le, ouvert_le))),
    -- Un litige tranché a une décision complète ; aucun autre n'en a.
    CONSTRAINT ck_disputes_decision CHECK ((statut = 'RESOLVED') = (en_faveur_de IS NOT NULL)
                                           AND (statut = 'RESOLVED') = (part_prestataire_pourcent IS NOT NULL)
                                           AND (statut = 'RESOLVED') = (motivation IS NOT NULL)
                                           AND (statut = 'RESOLVED') = (decide_par IS NOT NULL)),
    -- Part du prestataire cohérente avec le bénéficiaire (DecisionLitige) : un partage laisse une part à chacun.
    CONSTRAINT ck_disputes_part CHECK (CASE en_faveur_de
        WHEN 'CLIENT'      THEN part_prestataire_pourcent = 0
        WHEN 'PRESTATAIRE' THEN part_prestataire_pourcent = 100
        WHEN 'PARTAGE'     THEN part_prestataire_pourcent BETWEEN 1 AND 99
        ELSE en_faveur_de IS NULL
    END),
    -- Le retrait est définitif pour son auteur : un litige par auteur et par demande. Sert aussi d'index aux lectures
    -- par demande (colonne de tête).
    CONSTRAINT uq_disputes_demande_auteur UNIQUE (demande_id, auteur_id)
);

-- Au plus un litige non retiré par demande, même sous requêtes concurrentes : en cours, ou tranché (définitif).
-- Aligné sur StatutLitige.occupeLaDemande().
CREATE UNIQUE INDEX ux_disputes_un_seul_non_retire_par_demande ON disputes (demande_id) WHERE statut <> 'CLOSED';

-- File d'examen des administrateurs : un statut, le plus ancien ouvert d'abord.
CREATE INDEX idx_disputes_statut ON disputes (statut, ouvert_le);

-- Clés étrangères indexées : le contrôle RESTRICT à la suppression d'un compte parcourrait sinon toute la table.
CREATE INDEX idx_disputes_auteur ON disputes (auteur_id);
CREATE INDEX idx_disputes_decide_par ON disputes (decide_par);

COMMENT ON TABLE disputes IS
    'Litiges (#9) : signalement, médiation, arbitrage, puis décision d''un administrateur ou retrait. Un litige en cours bloque les fonds de sa demande (#5).';
