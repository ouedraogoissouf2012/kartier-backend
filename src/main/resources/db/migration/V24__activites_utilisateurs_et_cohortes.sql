-- #17 : analyse de cohortes, rétention à J+30, J+60 et J+90. Décisions et mesures : docs/adr/0006.
--
-- Kartier n'enregistre pas les connexions. Un utilisateur est donc actif quand il AGIT : une interaction est une action
-- qu'il a lui-même faite, enregistrée avec son auteur et sa date. Une ligne par interaction : utilisateur, instant,
-- nature. Seules y figurent les actions dont l'auteur est certain :
--   * écrit sur la ligne (client d'une demande, auteur d'un message, prestataire d'un devis, évaluateur, auteur d'un
--     litige, client d'un séquestre) ;
--   * ou imposé par le domaine : un devis n'est accepté ou refusé que par le client de sa demande (Devis), un litige
--     n'est escaladé que par l'une de ses deux parties (Litige.escalader : AUTEUR ou DEFENDEUR, le défendeur étant
--     l'autre participant de la demande), un séquestre n'est libéré sur confirmation que par son client.
-- Écartés, faute d'auteur ou de date fiable : les changements de statut d'une demande (seule la date de la dernière
-- modification est gardée, et une annulation peut venir des deux parties), la création d'une conversation (par l'un ou
-- l'autre), les modifications de profil (users.updated_at bouge aussi quand un administrateur agit sur le compte), les
-- notifications lues (sans date), les positions de suivi (effacées au plus tard 4 h après réception), les évaluations
-- archivées par V14 (écrites sans contrôle avant #25), les décisions des administrateurs.
-- Pour la pièce d'identité (KYC), seule la dernière soumission est datée : les précédentes ne comptent pas.
--
-- Une nouvelle action qui doit compter s'ajoute ici (CREATE OR REPLACE VIEW dans une nouvelle migration). Un changement
-- de type ou une suppression d'une colonne lue ici exige de recréer la vue dans la même migration (PostgreSQL le refuse
-- sinon) : c'est voulu, la définition d'une interaction ne change jamais par accident.
--
-- Lectures prévues : jointure avec des utilisateurs sur une période, avec des bornes de dates constantes. Chaque branche
-- expose l'utilisateur et la date par une colonne simple : PostgreSQL pousse ces conditions dans chaque branche, et ne lit
-- que les interactions de la période (mesuré : ADR 0006). Une branche dont l'utilisateur serait une expression (CASE …)
-- ne pourrait plus être lue par l'index de son utilisateur (lecture des interactions d'une personne) : d'où les deux
-- branches du défendeur d'un litige.
-- Aucun index n'est ajouté : la rétention lit les interactions d'une période en bloc ; des index (utilisateur, date) ne
-- servaient que des formulations par utilisateur, écartées parce qu'elles lisaient 60 à 100 fois plus de pages.
CREATE VIEW activites_utilisateurs (utilisateur_id, le, nature) AS
    -- Le client crée une demande.
    SELECT d.client_id, d.created_at, 'DEMANDE_CREEE'::varchar(30)
      FROM demandes d
    UNION ALL
    -- Message texte ou vocal, par l'une ou l'autre partie.
    SELECT m.auteur_id, m.created_at, 'MESSAGE_ENVOYE'
      FROM messages m
    UNION ALL
    -- Le prestataire chiffre une demande.
    SELECT dv.prestataire_id, dv.propose_le, 'DEVIS_PROPOSE'
      FROM devis dv
    UNION ALL
    -- Le client accepte ou refuse un devis (REMPLACE est la clôture causée par une nouvelle proposition du prestataire,
    -- déjà comptée par sa proposition).
    SELECT d.client_id, dv.cloture_le, 'DEVIS_REPONDU'
      FROM devis dv
      JOIN demandes d ON d.id = dv.demande_id
     WHERE dv.statut IN ('ACCEPTE', 'REFUSE')
    UNION ALL
    -- Note donnée à l'autre partie, à la soumission (pas à la révélation).
    SELECT e.evaluateur_id, e.created_at, 'EVALUATION_DONNEE'
      FROM evaluations e
    UNION ALL
    -- Le prestataire publie une offre de service.
    SELECT s.prestataire_id, s.created_at, 'SERVICE_PUBLIE'
      FROM services_offerts s
    UNION ALL
    -- Le prestataire soumet sa pièce d'identité (dernière soumission).
    SELECT k.prestataire_id, k.soumis_le, 'KYC_SOUMIS'
      FROM kyc_dossiers k
    UNION ALL
    -- L'auteur d'un litige l'ouvre, l'escalade ou le retire.
    SELECT l.auteur_id, a.le, a.nature
      FROM disputes l
     CROSS JOIN LATERAL (VALUES
               (l.ouvert_le, 'LITIGE_OUVERT'::varchar(30)),
               (CASE WHEN l.mediation_demandee_par = 'AUTEUR' THEN l.mediation_le END, 'LITIGE_ESCALADE'),
               (CASE WHEN l.arbitrage_demande_par = 'AUTEUR' THEN l.arbitrage_le END, 'LITIGE_ESCALADE'),
               (CASE WHEN l.statut = 'CLOSED' THEN l.clos_le END, 'LITIGE_RETIRE')) AS a (le, nature)
     WHERE a.le IS NOT NULL
    UNION ALL
    -- Le défendeur escalade : le client, quand le prestataire a ouvert le litige…
    SELECT d.client_id, a.le, 'LITIGE_ESCALADE'
      FROM disputes l
      JOIN demandes d ON d.id = l.demande_id
     CROSS JOIN LATERAL (VALUES
               (CASE WHEN l.mediation_demandee_par = 'DEFENDEUR' THEN l.mediation_le END),
               (CASE WHEN l.arbitrage_demande_par = 'DEFENDEUR' THEN l.arbitrage_le END)) AS a (le)
     WHERE l.role_auteur = 'PRESTATAIRE'
       AND a.le IS NOT NULL
    UNION ALL
    -- … et le prestataire, quand le client l'a ouvert.
    SELECT d.prestataire_id, a.le, 'LITIGE_ESCALADE'
      FROM disputes l
      JOIN demandes d ON d.id = l.demande_id
     CROSS JOIN LATERAL (VALUES
               (CASE WHEN l.mediation_demandee_par = 'DEFENDEUR' THEN l.mediation_le END),
               (CASE WHEN l.arbitrage_demande_par = 'DEFENDEUR' THEN l.arbitrage_le END)) AS a (le)
     WHERE l.role_auteur = 'CLIENT'
       AND d.prestataire_id IS NOT NULL
       AND a.le IS NOT NULL
    UNION ALL
    -- Le client paie (date de l'encaissement confirmé par le prestataire de paiement, #4).
    SELECT t.client_id, t.encaisse_le, 'PAIEMENT'
      FROM transactions t
     WHERE t.encaisse_le IS NOT NULL
    UNION ALL
    -- Le client confirme la prestation et libère les fonds.
    SELECT t.client_id, t.clos_le, 'PRESTATION_CONFIRMEE'
      FROM transactions t
     WHERE t.motif_cloture = 'CONFIRMATION_CLIENT';

COMMENT ON VIEW activites_utilisateurs IS
    'Interactions des utilisateurs (#17) : actions faites par l''utilisateur lui-même, avec leur date. Base de la rétention des cohortes (ADR 0006).';
