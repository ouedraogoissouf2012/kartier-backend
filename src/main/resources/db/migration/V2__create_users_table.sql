CREATE TYPE user_role AS ENUM ('CLIENT', 'PRESTATAIRE', 'ADMIN');

CREATE TABLE users (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    nom         VARCHAR(100) NOT NULL,
    email       VARCHAR(150) NOT NULL UNIQUE,
    telephone   VARCHAR(20),
    password    VARCHAR(255) NOT NULL,
    role        user_role NOT NULL DEFAULT 'CLIENT',
    photo_url   VARCHAR(500),
    quartier_id UUID REFERENCES quartiers(id) ON DELETE SET NULL,
    actif       BOOLEAN NOT NULL DEFAULT TRUE,
    created_at  TIMESTAMP NOT NULL DEFAULT NOW(),
    updated_at  TIMESTAMP NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_users_email   ON users(email);
CREATE INDEX idx_users_role    ON users(role);
CREATE INDEX idx_users_quartier ON users(quartier_id);
