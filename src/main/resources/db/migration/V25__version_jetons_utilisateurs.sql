-- #29 (ADR 0010) : version des jetons de chaque compte. Un jeton porte la version du compte à son émission (revendication
-- « ver ») ; toute activation ou désactivation l'incrémente, et un jeton d'une autre version n'ouvre plus de session, même
-- après une réactivation. Les comptes existants partent de 0 ; les jetons émis avant ce déploiement n'ont pas de version :
-- ils sont refusés (401 SESSION_REVOQUEE) et leurs titulaires se reconnectent.
ALTER TABLE users ADD COLUMN version_jetons INTEGER NOT NULL DEFAULT 0;

ALTER TABLE users ADD CONSTRAINT ck_users_version_jetons_positive_ou_nulle CHECK (version_jetons >= 0);
