-- Ajoute un champ de vérification manuelle pour les prestataires
ALTER TABLE users ADD COLUMN verifie BOOLEAN NOT NULL DEFAULT FALSE;
