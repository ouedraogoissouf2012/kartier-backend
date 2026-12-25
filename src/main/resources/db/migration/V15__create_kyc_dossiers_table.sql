-- #8 : vérification d'identité (KYC) des prestataires. Un dossier par prestataire, créé à sa première soumission :
-- un prestataire sans ligne est NOT_SUBMITTED (statut jamais enregistré).
--
-- Table dédiée plutôt que deux colonnes sur users (écart à l'issue, expliqué dans la PR) :
--   * la référence de la pièce d'identité ne voyage pas avec chaque User chargé (connexion, profil, listes admin) ;
--   * les services qui réécrivent un User entier (UpdateProfileService, ToggleUserActifService, #26) ne peuvent pas
--     effacer le statut KYC ;
--   * la décision (qui, quand, pourquoi) a sa place.
--
-- cle_document remplace le kyc_document_url de l'issue : c'est une clé opaque (UUID aléatoire, nom du fichier dans le
-- répertoire privé KARTIER_KYC_REPERTOIRE), jamais une URL ; la pièce n'est lisible que par l'API d'administration.
--
-- Les dates viennent de l'horloge de l'application, pas de NOW() : la réponse HTTP et la ligne relue portent la même
-- valeur.
CREATE TABLE kyc_dossiers (
    -- RESTRICT : supprimer un compte qui a déposé une pièce doit d'abord effacer le fichier (aucune cascade ne le
    -- ferait sur le disque).
    prestataire_id  UUID PRIMARY KEY REFERENCES users(id) ON DELETE RESTRICT,
    statut          VARCHAR(20) NOT NULL,
    cle_document    VARCHAR(36) NOT NULL,
    type_document   VARCHAR(10) NOT NULL,
    soumis_le       TIMESTAMP NOT NULL,
    decide_le       TIMESTAMP,
    decide_par      UUID REFERENCES users(id) ON DELETE RESTRICT,
    motif_refus     VARCHAR(400),
    -- Aligné sur StatutKyc : NOT_SUBMITTED n'est jamais enregistré.
    CONSTRAINT ck_kyc_statut CHECK (statut IN ('PENDING', 'APPROVED', 'REJECTED')),
    CONSTRAINT ck_kyc_type_document CHECK (type_document IN ('JPEG', 'PNG', 'PDF')),
    -- Défense en profondeur contre le parcours de chemin : seule la forme attribuée par le stockage est admise.
    CONSTRAINT ck_kyc_cle_document CHECK (cle_document ~ '^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$'),
    -- Un dossier en attente n'a pas de décision ; un dossier décidé a toujours sa date et son auteur.
    CONSTRAINT ck_kyc_decision CHECK ((statut = 'PENDING') = (decide_le IS NULL)
                                      AND (statut = 'PENDING') = (decide_par IS NULL)),
    -- Un refus a toujours un motif, et seul un refus en a un.
    CONSTRAINT ck_kyc_motif CHECK ((statut = 'REJECTED') = (motif_refus IS NOT NULL)),
    CONSTRAINT uq_kyc_cle_document UNIQUE (cle_document)
);

-- File d'examen des administrateurs : un statut, le plus ancien soumis d'abord.
CREATE INDEX idx_kyc_dossiers_statut ON kyc_dossiers (statut, soumis_le);

-- Clé étrangère indexée : le contrôle RESTRICT à la suppression d'un administrateur parcourrait sinon la table.
CREATE INDEX idx_kyc_dossiers_decide_par ON kyc_dossiers (decide_par);
