-- #12 : messages vocaux. Un message est un texte (TEXT) ou un message vocal (AUDIO), jamais les deux.
--
-- Un message vocal ne garde de son fichier que :
--   * cle_audio : clé opaque attribuée par le stockage (UUID aléatoire, nom du fichier chiffré dans le répertoire
--     privé des messages vocaux), jamais une URL ni un chemin : le fichier n'est lisible que par l'API, après contrôle
--     de la participation à la conversation ;
--   * format_audio : format réel, reconnu aux octets du fichier (M4A, OGG, MP3) ;
--   * duree_audio_ms : durée mesurée par le serveur, en millisecondes (jamais une valeur annoncée par le client).
--
-- Les messages existants deviennent des textes. La valeur par défaut 'TEXT' est conservée : pendant un déploiement,
-- une instance de la version précédente, qui ignore la colonne, continue d'écrire des textes valides.
--
-- La durée maximale (60 s) reste une règle du domaine, pas une contrainte : la changer ne demandera pas de migration.
-- Ces contraintes sont posées sur une table encore petite ; sur une table volumineuse, il faudrait les ajouter
-- NOT VALID puis les valider à part, pour ne pas bloquer les écritures pendant le parcours.
ALTER TABLE messages ADD COLUMN type VARCHAR(10) NOT NULL DEFAULT 'TEXT';
ALTER TABLE messages ALTER COLUMN contenu DROP NOT NULL;
ALTER TABLE messages ADD COLUMN cle_audio VARCHAR(36);
ALTER TABLE messages ADD COLUMN format_audio VARCHAR(10);
ALTER TABLE messages ADD COLUMN duree_audio_ms INTEGER;

ALTER TABLE messages ADD CONSTRAINT ck_messages_type CHECK (type IN ('TEXT', 'AUDIO'));
-- Un texte a un contenu ; un message vocal n'en a pas.
ALTER TABLE messages ADD CONSTRAINT ck_messages_texte CHECK ((type = 'TEXT') = (contenu IS NOT NULL));
-- Un message vocal a ses trois informations ; un texte n'en a aucune.
ALTER TABLE messages ADD CONSTRAINT ck_messages_audio CHECK (
    (type = 'AUDIO') = (cle_audio IS NOT NULL)
    AND (type = 'AUDIO') = (format_audio IS NOT NULL)
    AND (type = 'AUDIO') = (duree_audio_ms IS NOT NULL));
ALTER TABLE messages ADD CONSTRAINT ck_messages_format_audio CHECK (format_audio IN ('M4A', 'OGG', 'MP3'));
ALTER TABLE messages ADD CONSTRAINT ck_messages_duree_audio CHECK (duree_audio_ms > 0);
-- Défense en profondeur contre le parcours de chemin : seule la forme attribuée par le stockage est admise.
ALTER TABLE messages ADD CONSTRAINT ck_messages_cle_audio
    CHECK (cle_audio ~ '^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$');
-- Un fichier appartient à un seul message.
ALTER TABLE messages ADD CONSTRAINT uq_messages_cle_audio UNIQUE (cle_audio);
