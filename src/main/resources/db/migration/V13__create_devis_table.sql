-- #49 : devis émis par le prestataire d'une demande, accepté ou refusé par son client.
-- Le montant d'un devis ACCEPTE est la seule source du montant à payer (#4) : jamais une valeur fournie par le payeur.
--
-- Cycle de vie : PROPOSE, puis une seule clôture définitive vers ACCEPTE, REFUSE (client) ou REMPLACE (nouvelle
-- proposition du prestataire). Les dates viennent de l'horloge de l'application, pas de NOW() : la réponse HTTP
-- et la ligne relue portent la même valeur.
CREATE TABLE devis (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    -- RESTRICT : un devis est une pièce commerciale. Une demande ou un utilisateur qui en porte ne se supprime
    -- pas en silence (anonymiser plutôt que supprimer).
    demande_id      UUID NOT NULL REFERENCES demandes(id) ON DELETE RESTRICT,
    prestataire_id  UUID NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    -- Francs CFA (XOF) : pas de subdivision, donc un entier. La borne haute est une règle métier, portée par le
    -- domaine (Devis.MONTANT_MAX_XOF), pour pouvoir évoluer sans migration.
    montant_xof     BIGINT NOT NULL,
    description     VARCHAR(1000) NOT NULL,
    statut          VARCHAR(20) NOT NULL,
    propose_le      TIMESTAMP NOT NULL,
    expire_le       TIMESTAMP NOT NULL,
    cloture_le      TIMESTAMP,
    CONSTRAINT ck_devis_montant_positif CHECK (montant_xof > 0),
    CONSTRAINT ck_devis_statut CHECK (statut IN ('PROPOSE', 'ACCEPTE', 'REFUSE', 'REMPLACE')),
    CONSTRAINT ck_devis_expiration CHECK (expire_le > propose_le),
    -- Un devis en attente n'a pas de date de clôture ; un devis clos en a toujours une.
    CONSTRAINT ck_devis_cloture CHECK ((statut = 'PROPOSE') = (cloture_le IS NULL))
);

-- Un seul devis actif (en attente ou accepté) par demande, même sous requêtes concurrentes. Liste à garder
-- alignée sur StatutDevis.estActif().
CREATE UNIQUE INDEX ux_devis_actif_par_demande ON devis (demande_id) WHERE statut IN ('PROPOSE', 'ACCEPTE');

-- Historique d'une demande, le plus récent d'abord.
CREATE INDEX idx_devis_demande ON devis (demande_id, propose_le DESC);

-- Clé étrangère indexée : PostgreSQL ne le fait pas seul, et le contrôle RESTRICT à la suppression d'un
-- utilisateur parcourrait sinon toute la table.
CREATE INDEX idx_devis_prestataire ON devis (prestataire_id);
