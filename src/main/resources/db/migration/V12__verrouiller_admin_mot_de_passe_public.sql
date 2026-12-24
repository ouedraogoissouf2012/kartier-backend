-- #23 : le mot de passe de l'administrateur créé par V7 est public (il figure dans l'historique du dépôt).
-- Tout administrateur qui l'utilise encore est verrouillé : compte désactivé et mot de passe remplacé par une
-- valeur qui ne correspond à aucune empreinte BCrypt. Les administrateurs qui l'ont changé ne sont pas touchés.
--
-- Réactivation : démarrer l'application avec KARTIER_ADMIN_EMAIL et KARTIER_ADMIN_MOT_DE_PASSE
-- (voir docs/configuration.md). V7 n'est pas modifiée : Flyway refuserait une migration déjà appliquée
-- dont le contenu a changé.
--
-- CASE plutôt que AND : PostgreSQL ne garantit pas l'ordre d'évaluation d'un AND, et crypt() échoue sur une
-- valeur qui n'est pas une empreinte bcrypt. pgcrypto est activée par V7.
UPDATE users
SET password = '!verrouille:mot-de-passe-public-23',
    actif    = FALSE
WHERE role = 'ADMIN'
  AND CASE
        WHEN password LIKE '$2%' THEN password = crypt('Admin@2024', password)
        ELSE FALSE
      END;
