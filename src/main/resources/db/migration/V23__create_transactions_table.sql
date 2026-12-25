-- #5 : séquestre (escrow) des fonds d'une demande. Kartier détient le paiement du client jusqu'à la fin de la
-- prestation, puis le libère au prestataire, le rembourse au client, ou le répartit selon la décision d'un litige (#9).
-- Nom de la table imposé par l'issue ; colonnes en français, comme le reste du schéma. Décisions : docs/adr/0005.
--
-- Une ligne par devis accepté (#49) : son montant est le seul qui fasse foi. Statuts (StatutSequestre) : PENDING (aucun
-- fonds reçu), HELD (encaissement confirmé par le prestataire de paiement, #4), RELEASED / REFUNDED / SPLIT (fonds
-- attribués, définitif), CANCELLED (demande annulée avant tout paiement). Un séquestre réglé porte un ordre de règlement
-- à transmettre au prestataire de paiement (reglement) : TRANSMIS dit que l'ordre a été accepté, jamais que l'argent
-- est arrivé.
--
-- Les règles sont portées par le domaine (Sequestre) ; la base refuse en plus tout séquestre incohérent, même écrit sans
-- passer par lui. Les dates viennent de l'horloge de l'application, pas de NOW().
CREATE TABLE transactions (
    id                     UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    -- RESTRICT : un séquestre est une pièce comptable. Une demande, un devis, un compte ou un litige qui en porte ne
    -- se supprime pas en silence (anonymiser plutôt que supprimer), comme pour les devis et les litiges.
    demande_id             UUID NOT NULL REFERENCES demandes(id) ON DELETE RESTRICT,
    devis_id               UUID NOT NULL REFERENCES devis(id) ON DELETE RESTRICT,
    -- Parties figées à l'ouverture : le payeur, et le prestataire qui a émis le devis.
    client_id              UUID NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    prestataire_id         UUID NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    -- Francs CFA (XOF) : pas de subdivision. Copié du devis accepté, jamais modifié.
    montant_xof            BIGINT NOT NULL,
    statut                 VARCHAR(20) NOT NULL,
    cree_le                TIMESTAMP NOT NULL,
    -- Encaissement confirmé par le prestataire de paiement (#4) : sa référence et sa date.
    reference_encaissement VARCHAR(100),
    encaisse_le            TIMESTAMP,
    -- Clôture : annulation, ou règlement (libération, remboursement, répartition).
    motif_cloture          VARCHAR(30),
    clos_le                TIMESTAMP,
    part_prestataire_xof   BIGINT,
    part_client_xof        BIGINT,
    -- Litige dont la décision a fixé la répartition.
    litige_id              UUID REFERENCES disputes(id) ON DELETE RESTRICT,
    -- Ordre de règlement : à transmettre, puis transmis (accepté par le prestataire de paiement, sous sa référence).
    reglement              VARCHAR(20),
    reference_reglement    VARCHAR(100),
    reglement_transmis_le  TIMESTAMP,

    CONSTRAINT ck_transactions_montant_positif CHECK (montant_xof > 0),
    -- Aligné sur StatutSequestre, MotifCloture et StatutReglement.
    CONSTRAINT ck_transactions_statut CHECK (statut IN ('PENDING', 'HELD', 'RELEASED', 'REFUNDED', 'SPLIT', 'CANCELLED')),
    CONSTRAINT ck_transactions_motif CHECK (motif_cloture IN ('CONFIRMATION_CLIENT', 'LIBERATION_AUTOMATIQUE',
                                                              'DECISION_LITIGE', 'DEMANDE_ANNULEE')),
    CONSTRAINT ck_transactions_reglement CHECK (reglement IN ('A_TRANSMETTRE', 'TRANSMIS')),
    -- Un encaissement a sa référence et sa date, et lui seul ; tout statut qui détient ou a réglé des fonds en a un,
    -- aucun autre.
    CONSTRAINT ck_transactions_encaissement CHECK ((reference_encaissement IS NULL) = (encaisse_le IS NULL)
        AND (encaisse_le IS NOT NULL) = (statut IN ('HELD', 'RELEASED', 'REFUNDED', 'SPLIT'))),
    -- Clos (annulé ou réglé) : un motif et une date ; ouvert (en attente, détenu) : ni l'un ni l'autre.
    CONSTRAINT ck_transactions_cloture CHECK ((motif_cloture IS NULL) = (clos_le IS NULL)
        AND (clos_le IS NOT NULL) = (statut IN ('RELEASED', 'REFUNDED', 'SPLIT', 'CANCELLED'))),
    -- Une annulation ne concerne qu'une demande annulée.
    CONSTRAINT ck_transactions_annulation CHECK (statut <> 'CANCELLED' OR motif_cloture = 'DEMANDE_ANNULEE'),
    -- Répartition : seulement pour des fonds réglés ; parts positives, de somme exacte, cohérentes avec le statut.
    -- IS NOT DISTINCT FROM et COALESCE : une part absente rend la condition fausse, pas inconnue (une contrainte CHECK
    -- inconnue est satisfaite).
    CONSTRAINT ck_transactions_repartition CHECK (CASE statut
        WHEN 'RELEASED' THEN part_prestataire_xof IS NOT DISTINCT FROM montant_xof AND part_client_xof IS NOT DISTINCT FROM 0
        WHEN 'REFUNDED' THEN part_prestataire_xof IS NOT DISTINCT FROM 0 AND part_client_xof IS NOT DISTINCT FROM montant_xof
        WHEN 'SPLIT'    THEN COALESCE(part_prestataire_xof, 0) > 0 AND COALESCE(part_client_xof, 0) > 0
                             AND part_prestataire_xof + part_client_xof = montant_xof
        ELSE part_prestataire_xof IS NULL AND part_client_xof IS NULL
    END),
    -- Le litige appliqué accompagne une décision de litige, et elle seule.
    CONSTRAINT ck_transactions_litige CHECK ((litige_id IS NOT NULL) = (motif_cloture IS NOT DISTINCT FROM 'DECISION_LITIGE')),
    -- Un ordre de règlement existe pour des fonds réglés, et pour eux seuls ; transmis, il a sa référence et sa date.
    CONSTRAINT ck_transactions_ordre CHECK ((reglement IS NOT NULL) = (statut IN ('RELEASED', 'REFUNDED', 'SPLIT'))),
    CONSTRAINT ck_transactions_transmission CHECK ((reglement IS NOT DISTINCT FROM 'TRANSMIS') = (reference_reglement IS NOT NULL)
        AND (reference_reglement IS NULL) = (reglement_transmis_le IS NULL)),
    CONSTRAINT ck_transactions_chronologie CHECK (
        (encaisse_le IS NULL OR encaisse_le >= cree_le)
        AND (clos_le IS NULL OR clos_le >= cree_le)
        AND (reglement_transmis_le IS NULL OR reglement_transmis_le >= clos_le)),
    -- Un séquestre par demande et par devis (un seul devis accepté par demande, #49) ; une référence d'encaissement
    -- n'appartient qu'à un séquestre. Les deux premières servent aussi d'index aux lectures.
    CONSTRAINT uq_transactions_demande UNIQUE (demande_id),
    CONSTRAINT uq_transactions_devis UNIQUE (devis_id),
    CONSTRAINT uq_transactions_reference_encaissement UNIQUE (reference_encaissement)
);

-- Présélection de la tâche planifiée : séquestres encore ouverts (petite partie de la table avec le temps).
CREATE INDEX idx_transactions_ouverts ON transactions (cree_le) WHERE statut IN ('PENDING', 'HELD');

-- Ordres de règlement à transmettre, le plus anciennement réglé d'abord.
CREATE INDEX idx_transactions_a_transmettre ON transactions (clos_le) WHERE reglement = 'A_TRANSMETTRE';

-- Clés étrangères indexées : le contrôle RESTRICT à la suppression d'un compte ou d'un litige parcourrait sinon toute
-- la table.
CREATE INDEX idx_transactions_client ON transactions (client_id);
CREATE INDEX idx_transactions_prestataire ON transactions (prestataire_id);
CREATE INDEX idx_transactions_litige ON transactions (litige_id);

-- Tout devis déjà accepté avant cette migration reçoit son séquestre, en attente de paiement : aucun paiement n'a pu
-- avoir lieu (#4 n'existe pas). La tâche planifiée annulera ceux dont la demande est annulée.
INSERT INTO transactions (demande_id, devis_id, client_id, prestataire_id, montant_xof, statut, cree_le)
SELECT dv.demande_id, dv.id, d.client_id, dv.prestataire_id, dv.montant_xof, 'PENDING', dv.cloture_le
FROM devis dv
JOIN demandes d ON d.id = dv.demande_id
WHERE dv.statut = 'ACCEPTE';

COMMENT ON TABLE transactions IS
    'Séquestres (#5) : paiement d''une demande détenu par Kartier jusqu''à la fin de la prestation, puis libéré, remboursé ou réparti. Un litige en cours bloque tout mouvement (#9).';
