-- Surge pricing (#14) : chaque lecture compte les demandes OUVERTE, localisées, créées dans les 24 dernières heures.
-- Index partiel : il ne contient que ces demandes (ouvertes et localisées), triées par date de création. La fenêtre en
-- lit une tranche, sans parcourir les demandes ouvertes plus anciennes (rien ne les expire) ni les autres statuts.
-- Création non concurrente, comme les index précédents : elle bloque les écritures sur demandes le temps de la
-- construction, brève tant que la table reste modeste.
CREATE INDEX idx_demandes_ouvertes_localisees_par_date
    ON demandes (created_at)
    WHERE statut = 'OUVERTE' AND latitude IS NOT NULL AND longitude IS NOT NULL;
