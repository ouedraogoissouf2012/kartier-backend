-- Convertit les colonnes de type enum PostgreSQL custom en VARCHAR
-- pour assurer la compatibilité avec Hibernate 6 (EnumType.STRING)

-- ── services_offerts.categorie ────────────────────────────────────────────
ALTER TABLE services_offerts
    ALTER COLUMN categorie TYPE VARCHAR(50) USING categorie::TEXT;

-- ── demandes.categorie ────────────────────────────────────────────────────
ALTER TABLE demandes
    ALTER COLUMN categorie TYPE VARCHAR(50) USING categorie::TEXT;

-- ── demandes.statut ───────────────────────────────────────────────────────
ALTER TABLE demandes ALTER COLUMN statut DROP DEFAULT;

ALTER TABLE demandes
    ALTER COLUMN statut TYPE VARCHAR(20) USING statut::TEXT;

ALTER TABLE demandes ALTER COLUMN statut SET DEFAULT 'OUVERTE';

-- ── Supprimer les types enum devenus inutiles ─────────────────────────────
DROP TYPE IF EXISTS categorie_service;
DROP TYPE IF EXISTS statut_demande;
