CREATE TYPE statut_demande AS ENUM (
    'OUVERTE',
    'EN_COURS',
    'TERMINEE',
    'ANNULEE'
);

CREATE TABLE demandes (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    client_id       UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    prestataire_id  UUID REFERENCES users(id) ON DELETE SET NULL,
    categorie       categorie_service NOT NULL,
    titre           VARCHAR(150) NOT NULL,
    description     VARCHAR(1000),
    adresse         VARCHAR(255),
    latitude        DOUBLE PRECISION,
    longitude       DOUBLE PRECISION,
    statut          statut_demande NOT NULL DEFAULT 'OUVERTE',
    created_at      TIMESTAMP NOT NULL DEFAULT NOW(),
    updated_at      TIMESTAMP NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_demandes_client      ON demandes(client_id);
CREATE INDEX idx_demandes_prestataire ON demandes(prestataire_id);
CREATE INDEX idx_demandes_categorie   ON demandes(categorie);
CREATE INDEX idx_demandes_statut      ON demandes(statut);
