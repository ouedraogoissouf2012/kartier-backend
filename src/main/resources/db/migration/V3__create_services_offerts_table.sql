CREATE TYPE categorie_service AS ENUM (
    'PLOMBERIE',
    'ELECTRICITE',
    'JARDINAGE',
    'MENAGE',
    'GARDIENNAGE',
    'COURS_PARTICULIERS',
    'DEMENAGEMENT',
    'PEINTURE',
    'INFORMATIQUE',
    'CUISINE',
    'BABY_SITTING',
    'AUTRE'
);

CREATE TABLE services_offerts (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    prestataire_id  UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    categorie       categorie_service NOT NULL,
    titre           VARCHAR(150) NOT NULL,
    description     VARCHAR(1000),
    tarif           DECIMAL(10, 2),
    disponible      BOOLEAN NOT NULL DEFAULT TRUE,
    created_at      TIMESTAMP NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_services_prestataire  ON services_offerts(prestataire_id);
CREATE INDEX idx_services_categorie    ON services_offerts(categorie);
CREATE INDEX idx_services_disponible   ON services_offerts(disponible);
