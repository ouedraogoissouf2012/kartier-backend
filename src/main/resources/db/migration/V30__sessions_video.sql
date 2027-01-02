-- #40 : consultation vidéo pour devis à distance. Décisions et compromis : docs/adr/0019.
--
-- Une seule table : le journal des sessions. Les signaux de négociation (SDP, candidats ICE) ne sont PAS enregistrés
-- — ils portent les adresses IP des deux appareils, et le serveur ne fait que les relayer.

CREATE TABLE sessions_video (
    id              UUID PRIMARY KEY,
    -- La session disparaît avec sa demande : elle n'a aucun sens sans elle.
    demande_id      UUID NOT NULL REFERENCES demandes(id) ON DELETE CASCADE,
    -- Celui qui propose et celui qu'on invite. NO ACTION plutôt que RESTRICT : ces deux colonnes désignent le client
    -- et le prestataire de la demande, dont la suppression fait déjà disparaître la demande (et donc la session) en
    -- cascade ; RESTRICT bloquerait cette cascade légitime.
    initiateur_id   UUID NOT NULL REFERENCES users(id) ON DELETE NO ACTION,
    destinataire_id UUID NOT NULL REFERENCES users(id) ON DELETE NO ACTION,
    statut          VARCHAR(20) NOT NULL,
    proposee_le     TIMESTAMP NOT NULL,
    -- Renseignée quand le destinataire rejoint ; NULL s'il a décliné ou n'a jamais répondu.
    rejointe_le     TIMESTAMP,
    -- Renseignée à la clôture (raccrochage ou refus) ; NULL tant que la session est ouverte.
    close_le        TIMESTAMP,
    -- Aligné sur StatutSessionVideo : un état ajouté sans toucher cette contrainte échoue à l'écriture.
    CONSTRAINT ck_session_video_statut CHECK (statut IN ('PROPOSEE', 'EN_COURS', 'TERMINEE', 'REFUSEE')),
    -- Une consultation demande deux personnes différentes : la règle du domaine, doublée ici.
    CONSTRAINT ck_session_video_participants CHECK (initiateur_id <> destinataire_id),
    -- Les dates disent la même chose que le statut, sinon la durée du journal serait fausse :
    --   EN_COURS  : rejointe, pas close ;
    --   TERMINEE  : close, rejointe ou non (on peut retirer une proposition sans réponse) ;
    --   REFUSEE   : close sans avoir été rejointe ;
    --   PROPOSEE  : ni l'une ni l'autre.
    CONSTRAINT ck_session_video_dates CHECK (
        CASE statut
            WHEN 'PROPOSEE' THEN rejointe_le IS NULL AND close_le IS NULL
            WHEN 'EN_COURS' THEN rejointe_le IS NOT NULL AND close_le IS NULL
            WHEN 'TERMINEE' THEN close_le IS NOT NULL
            WHEN 'REFUSEE'  THEN rejointe_le IS NULL AND close_le IS NOT NULL
        END
    ),
    -- Une conversation ne se termine pas avant d'avoir commencé.
    CONSTRAINT ck_session_video_chronologie CHECK (
        (rejointe_le IS NULL OR rejointe_le >= proposee_le)
        AND (close_le IS NULL OR close_le >= COALESCE(rejointe_le, proposee_le))
    )
);

-- Journal d'une demande, de la plus récente à la plus ancienne (ConsulterSessionsVideoUseCase).
CREATE INDEX idx_sessions_video_demande ON sessions_video (demande_id, proposee_le DESC);

-- Dernier rempart de « une seule consultation à la fois », pour la part qui s'exprime en SQL : une session rejointe
-- n'expire jamais, donc « au plus une EN_COURS par demande » est vrai à tout instant et ne dépend pas de l'heure.
--
-- La règle complète — au plus une session VIVANTE, c'est-à-dire ni close ni expirée — ne peut PAS devenir un index :
-- son prédicat dépend de l'heure courante, qu'un index ne connaît pas. Elle est tenue par le verrou que
-- OuvrirSessionVideoService pose sur la demande (SELECT … FOR UPDATE), comme à l'ouverture d'un litige (#9). Un index
-- sur les statuts non clos aurait été pire qu'utile : il interdirait d'ouvrir une nouvelle consultation tant qu'une
-- proposition expirée traîne, alors que le domaine la considère morte.
CREATE UNIQUE INDEX uq_sessions_video_en_cours ON sessions_video (demande_id) WHERE statut = 'EN_COURS';
