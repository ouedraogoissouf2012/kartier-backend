-- Convertit les colonnes de type enum PostgreSQL custom en VARCHAR
-- pour assurer la compatibilité avec Hibernate 6 (EnumType.STRING)

-- 1. Supprimer le DEFAULT qui dépend du type user_role
ALTER TABLE users ALTER COLUMN role DROP DEFAULT;

-- 2. Convertir la colonne en VARCHAR
ALTER TABLE users
    ALTER COLUMN role TYPE VARCHAR(20) USING role::TEXT;

-- 3. Remettre un DEFAULT en VARCHAR
ALTER TABLE users ALTER COLUMN role SET DEFAULT 'CLIENT';

-- 4. Supprimer le type enum devenu inutile
DROP TYPE IF EXISTS user_role;
