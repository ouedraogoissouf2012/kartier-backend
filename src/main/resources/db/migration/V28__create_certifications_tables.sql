-- #38 : badge « Artisan Certifié Kartier ». Décisions et seuils : docs/adr/0017.
--
-- Deux tables, parce que ce sont deux choses différentes :
--   * certifications : l'état courant du dossier d'un prestataire, une ligne au plus, modifiée à chaque transition ;
--   * certification_historique : en ajout seul, une ligne par action survenue — c'est le critère « historique des
--     décisions admin » de l'issue. Reconstituer cet historique depuis l'état courant est impossible : une nouvelle
--     demande après un refus efface la décision précédente de la ligne courante.
--
-- L'historique porte aussi les demandes du prestataire, pas seulement les décisions : sans elles, deux refus
-- successifs se liraient comme deux décisions sur un même dossier, alors qu'une demande les sépare.
--
-- Les dates viennent de l'horloge de l'application, pas de NOW() : la réponse HTTP et la ligne relue portent la même
-- valeur.
--
-- La colonne users.verifie (V10) n'est pas remplacée : l'attribution du badge la met à VRAI (c'est la source de la
-- métrique VERIFICATION du Trust Score, #6), mais le badge lui-même se lit ici, et lui seul. Voir ADR 0017.
CREATE TABLE certifications (
    -- CASCADE : un compte supprimé emporte son dossier ; aucun fichier n'y est attaché, contrairement au KYC (V15).
    prestataire_id      UUID PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
    statut              VARCHAR(20) NOT NULL,
    demandee_le         TIMESTAMP NOT NULL,
    prise_en_revue_le   TIMESTAMP,
    -- RESTRICT : l'administrateur qui a pris le dossier ne disparaît pas d'une trace de décision. Ce sont toujours des
    -- administrateurs, jamais le prestataire : aucune suppression en cascade ne peut entrer en conflit avec ce refus.
    prise_en_revue_par  UUID REFERENCES users(id) ON DELETE RESTRICT,
    decidee_le          TIMESTAMP,
    decidee_par         UUID REFERENCES users(id) ON DELETE RESTRICT,
    motif_refus         VARCHAR(400),
    -- Aligné sur StatutCertification : NON_DEMANDEE n'est jamais enregistré (c'est l'absence de ligne).
    CONSTRAINT ck_certification_statut CHECK (statut IN ('DEMANDEE', 'EN_REVUE', 'CERTIFIEE', 'REFUSEE')),
    -- Une prise en revue a sa date et son auteur ensemble, ou ni l'un ni l'autre.
    CONSTRAINT ck_certification_revue CHECK ((prise_en_revue_le IS NULL) = (prise_en_revue_par IS NULL)),
    -- Un dossier seulement demandé n'a jamais été pris en revue ; les suivants peuvent l'avoir été (la revue n'est pas
    -- un passage obligé : un dossier manifeste se tranche directement).
    CONSTRAINT ck_certification_revue_apres_demande CHECK (statut <> 'DEMANDEE' OR prise_en_revue_le IS NULL),
    -- Un dossier qui attend l'administration n'a pas de décision ; un dossier décidé a toujours sa date et son auteur.
    CONSTRAINT ck_certification_decision CHECK ((statut IN ('DEMANDEE', 'EN_REVUE')) = (decidee_le IS NULL)
                                                AND (statut IN ('DEMANDEE', 'EN_REVUE')) = (decidee_par IS NULL)),
    -- Un refus a toujours un motif, et seul un refus en a un.
    CONSTRAINT ck_certification_motif CHECK ((statut = 'REFUSEE') = (motif_refus IS NOT NULL))
);

-- File d'examen des administrateurs : un statut, la demande la plus ancienne d'abord (#32, ADR 0013).
CREATE INDEX idx_certifications_statut ON certifications (statut, demandee_le);

-- Clés étrangères indexées : le contrôle RESTRICT à la suppression d'un administrateur parcourrait sinon la table.
CREATE INDEX idx_certifications_revue_par ON certifications (prise_en_revue_par);
CREATE INDEX idx_certifications_decidee_par ON certifications (decidee_par);

CREATE TABLE certification_historique (
    id             UUID PRIMARY KEY,
    prestataire_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    statut         VARCHAR(20) NOT NULL,
    -- NO ACTION (et non RESTRICT) : l'auteur d'une demande EST le prestataire, dont la suppression efface ces lignes en
    -- cascade. RESTRICT refuserait la suppression avant que la cascade n'ait lieu ; NO ACTION, vérifié en fin
    -- d'instruction, la laisse s'appliquer. Pour un administrateur, dont rien n'efface les lignes, il refuse tout autant
    -- la suppression : la trace de qui a décidé ne se perd pas.
    auteur_id      UUID NOT NULL REFERENCES users(id),
    motif          VARCHAR(400),
    survenu_le     TIMESTAMP NOT NULL,
    CONSTRAINT ck_certification_historique_statut
        CHECK (statut IN ('DEMANDEE', 'EN_REVUE', 'CERTIFIEE', 'REFUSEE')),
    -- Même règle que sur l'état courant : un refus a son motif, et lui seul.
    CONSTRAINT ck_certification_historique_motif CHECK ((statut = 'REFUSEE') = (motif IS NOT NULL))
);

-- Lecture de l'historique d'un dossier, de l'action la plus ancienne à la plus récente ; l'identifiant départage deux
-- actions de même date, pour un ordre total.
CREATE INDEX idx_certification_historique_dossier
    ON certification_historique (prestataire_id, survenu_le, id);

-- Clé étrangère indexée, comme ci-dessus.
CREATE INDEX idx_certification_historique_auteur ON certification_historique (auteur_id);
