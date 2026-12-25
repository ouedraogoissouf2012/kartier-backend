-- #11 : suivi en temps réel du prestataire en chemin vers une demande.
--
-- Une position GPS est une donnée personnelle sensible. Minimisation :
--   * une seule ligne par demande (clé primaire demande_id) : la dernière position reçue remplace la précédente,
--     aucun trajet n'est conservé ;
--   * ni identité du prestataire (déduite de la demande), ni précision, ni horodatage du téléphone ;
--   * conservation de 4 h au plus après réception (PositionSuivi.DUREE_CONSERVATION) : les lectures ignorent une
--     position expirée, puis la purge planifiée l'efface (index sur recue_le) ;
--   * effacement immédiat à la clôture de la demande (UpdateDemandeStatutService), et avec la demande elle-même
--     (ON DELETE CASCADE).
-- recue_le vient de l'horloge de l'application (même fuseau que le reste du schéma, TIMESTAMP sans fuseau).
CREATE TABLE positions_suivi (
    demande_id  UUID PRIMARY KEY REFERENCES demandes(id) ON DELETE CASCADE,
    latitude    DOUBLE PRECISION NOT NULL,
    longitude   DOUBLE PRECISION NOT NULL,
    recue_le    TIMESTAMP NOT NULL,
    -- Défense en profondeur derrière le domaine (GeoLocation). NaN et ±Infinity échouent aussi à BETWEEN.
    CONSTRAINT ck_positions_suivi_latitude CHECK (latitude BETWEEN -90 AND 90),
    CONSTRAINT ck_positions_suivi_longitude CHECK (longitude BETWEEN -180 AND 180)
);

CREATE INDEX idx_positions_suivi_recue_le ON positions_suivi (recue_le);

COMMENT ON TABLE positions_suivi IS
    'Dernière position du prestataire par demande EN_COURS (#11) : une ligne au plus, effacée à la clôture ou 4 h après réception.';
