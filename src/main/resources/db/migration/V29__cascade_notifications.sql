-- #39 : cascade push → SMS → WhatsApp. Décisions, seuils et compromis : docs/adr/0018.
--
-- Trois choses, et elles sont distinctes :
--   1. la date d'ouverture d'une notification : c'est elle qui arrête la cascade, et « lue » seul ne la datait pas ;
--   2. la trace des envois, une ligne par couple (notification, canal) : c'est l'unicité de ce couple qui rend
--      l'escalade idempotente, y compris entre plusieurs instances de l'application ;
--   3. les canaux refusés, et eux seuls : un utilisateur qui n'a rien réglé accepte tout et n'a aucune ligne, donc un
--      canal ajouté plus tard est accepté sans qu'il ait à revenir dans ses réglages.

-- 1. Date d'ouverture --------------------------------------------------------------------------------------------
ALTER TABLE notifications ADD COLUMN lue_le TIMESTAMP;

-- Reprise des notifications déjà lues : leur vraie date d'ouverture n'a jamais été enregistrée, et l'inventer serait
-- mentir. Leur date de création en tient lieu — elle est antérieure à l'ouverture, donc elle ne peut pas faire
-- escalader une notification déjà lue, ce qui est la seule chose que cette colonne décide.
UPDATE notifications SET lue_le = created_at WHERE lue = TRUE;

-- « lue » et sa date disent la même chose : l'une sans l'autre serait une incohérence silencieuse.
ALTER TABLE notifications ADD CONSTRAINT ck_notification_lue CHECK (lue = (lue_le IS NOT NULL));

-- File de la planification : les non lues, la plus ancienne d'abord. Index partiel : une boîte de réception est
-- surtout faite de notifications lues, et elles n'y entrent pas.
CREATE INDEX idx_notifications_a_escalader ON notifications (created_at) WHERE lue = FALSE;

-- 2. Trace des envois --------------------------------------------------------------------------------------------
CREATE TABLE notification_envois (
    notification_id UUID NOT NULL REFERENCES notifications(id) ON DELETE CASCADE,
    canal           VARCHAR(20) NOT NULL,
    -- Posée à la réservation, avant tout envoi : c'est la clé primaire qui départage deux instances concurrentes.
    tente_le        TIMESTAMP NOT NULL,
    -- NULL entre la réservation et la réponse du fournisseur, puis ENVOYE ou INDISPONIBLE. Une ligne restée à NULL
    -- signale un processus interrompu entre les deux : la notification reste dans la boîte, la cascade continue.
    issue           VARCHAR(20),
    -- Référence donnée par le fournisseur, ou raison de son indisponibilité. Jamais un numéro de téléphone ni un
    -- jeton d'appareil : ces données ne traversent pas la couche application.
    detail          VARCHAR(300),
    PRIMARY KEY (notification_id, canal),
    -- Aligné sur CanalNotification.escalades() : IN_APP n'est pas un canal d'envoi, c'est la boîte de réception.
    CONSTRAINT ck_envoi_canal CHECK (canal IN ('PUSH', 'SMS', 'WHATSAPP')),
    CONSTRAINT ck_envoi_issue CHECK (issue IS NULL OR issue IN ('ENVOYE', 'INDISPONIBLE'))
);

-- 3. Canaux refusés ----------------------------------------------------------------------------------------------
-- Pas de table « préférences » parente : l'absence de ligne EST le réglage par défaut. Une ligne par refus, donc
-- aucune migration à écrire le jour où un canal s'ajoute.
CREATE TABLE notification_canaux_refuses (
    utilisateur_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    canal          VARCHAR(20) NOT NULL,
    refuse_le      TIMESTAMP NOT NULL DEFAULT NOW(),
    PRIMARY KEY (utilisateur_id, canal),
    -- La boîte de réception ne se refuse pas : la règle du domaine, doublée ici.
    CONSTRAINT ck_refus_canal CHECK (canal IN ('PUSH', 'SMS', 'WHATSAPP'))
);
