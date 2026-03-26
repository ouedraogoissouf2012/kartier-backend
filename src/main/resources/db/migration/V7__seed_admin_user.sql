-- Activation de l'extension pgcrypto pour le hachage BCrypt
CREATE EXTENSION IF NOT EXISTS pgcrypto;

-- Insertion de l'utilisateur administrateur par défaut
-- Email    : admin@kartier.com
-- Password : Admin@2024
INSERT INTO users (nom, email, telephone, password, role, actif)
VALUES (
    'Admin Kartier',
    'admin@kartier.com',
    '0600000000',
    crypt('Admin@2024', gen_salt('bf', 10)),
    'ADMIN',
    TRUE
)
ON CONFLICT (email) DO NOTHING;
