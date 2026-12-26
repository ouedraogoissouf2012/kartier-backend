-- #32 (ADR 0013) : lecture des listes par pages, par clé de tri (date, identifiant), décroissante.
--
-- Une page lit au plus taille + 1 lignes « après » une position : avec un index (propriétaire, date, identifiant), la
-- lecture commence à la position et s'arrête à la fin de la page, quelle que soit sa profondeur. Mesuré (PostgreSQL 15,
-- plans EXPLAIN ANALYZE des requêtes de Hibernate, paramètres liés) :
--   - notifications d'un destinataire qui en a 50 000 : 27 à 45 ms et 649 pages lues (toutes ses notifications lues puis
--     triées) -> 0,08 ms ;
--   - comptes de l'administration (50 000) : parcours séquentiel et tri, 28 à 54 ms -> 0,09 ms ;
--   - historique d'une conversation : direct, au lieu de dépendre de l'index global par date (idx_messages_created, gardé
--     pour les cohortes, ADR 0006) ou d'un tri de toute la conversation.
-- Les autres listes sont déjà servies par un index existant (devis : idx_devis_demande ; files d'examen :
-- idx_kyc_dossiers_statut, idx_disputes_statut) ou restent petites par propriétaire (demandes, conversations).
--
-- Les deux index remplacés sont des préfixes stricts des nouveaux : toute recherche par conversation ou par destinataire
-- (dont les suppressions en cascade) est servie par le nouvel index. idx_notifications_non_lue (compteur des non lues)
-- est gardé. Index créés sans CONCURRENTLY : Flyway exécute la migration dans une transaction, et les tables sont encore
-- petites (verrou d'écriture de quelques instants au déploiement).

CREATE INDEX idx_messages_conversation_chrono ON messages (conversation_id, created_at DESC, id DESC);
DROP INDEX idx_messages_conversation;

CREATE INDEX idx_notifications_destinataire_chrono ON notifications (user_id, created_at DESC, id DESC);
DROP INDEX idx_notifications_user;

CREATE INDEX idx_users_inscription ON users (created_at DESC, id DESC);
