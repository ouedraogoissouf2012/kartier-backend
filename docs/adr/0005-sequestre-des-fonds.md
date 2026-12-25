# ADR 0005 : séquestre des fonds (escrow), sans prestataire de paiement

- **Statut** : proposé, 2026-12-25 (#5), à valider par le propriétaire du dépôt (décisions marquées **[à valider]**)
- **Contexte** : #5 demande que les fonds soient bloqués à la réservation et libérés au prestataire après validation de
  la prestation : table `transactions` (PENDING / HELD / RELEASED / REFUNDED), `hold()`, `release()`, `refund()`,
  libération automatique après 48 h sans litige. Le montant est celui du devis accepté (#49). Les litiges (#9, ADR 0002)
  ont posé un contrat que le séquestre doit appliquer. Le prestataire de paiement (Flutterwave, #4) **n'existe pas** :
  il attend les clés sandbox du propriétaire. Le séquestre doit donc fonctionner sans lui, et rien ne doit prétendre
  qu'un argent a bougé.

## Modèle

Domaine `Sequestre` (paquet `domain.model.sequestre`), table `transactions` (nom imposé par l'issue, colonnes en
français comme le reste du schéma), une ligne par devis accepté.

| Statut | Sens | Entrée |
|---|---|---|
| `PENDING` | devis accepté, **aucun fonds reçu**, paiement attendu | acceptation du devis |
| `HELD` | Kartier détient les fonds | encaissement confirmé par le prestataire de paiement (#4) |
| `RELEASED` | tout au prestataire | confirmation du client, libération automatique, décision de litige |
| `REFUNDED` | tout au client | demande annulée, décision de litige |
| `SPLIT` | une part à chacun | décision de litige partagée |
| `CANCELLED` | demande annulée avant tout paiement, plus rien n'est attendu | tâche planifiée |

Transitions : `PENDING → HELD | CANCELLED`, `HELD → RELEASED | REFUNDED | SPLIT`, `CANCELLED → REFUNDED` (paiement arrivé
après l'annulation), les trois statuts réglés sont définitifs. Source unique : `StatutSequestre`, testée sur les 36
couples, alignée sur `ck_transactions_statut`.

Un séquestre réglé porte un **ordre de règlement** (`reglement`) : `A_TRANSMETTRE`, puis `TRANSMIS` quand le prestataire
de paiement l'a accepté sous sa référence. `TRANSMIS` ne dit pas que l'argent est arrivé : la confirmation de
l'exécution appartient à #4.

## Décisions

1. **Deux statuts de plus que l'issue.** `SPLIT` : la décision partagée d'un litige (#9) n'est ni une libération ni un
   remboursement. `CANCELLED` : un séquestre ouvert à l'acceptation d'un devis sur une demande ensuite annulée ne doit
   pas rester « en attente de paiement » pour toujours. Le statut d'un règlement découle des **montants réellement
   attribués** : une décision partagée dont la part du prestataire s'arrondit à 0 franc est un `REFUNDED`.
2. **Un use case par opération** au lieu d'un `EscrowUseCase` à trois méthodes (règle ArchUnit « 1 use case =
   1 `execute` ») : `EnregistrerEncaissement` (hold), `LibererSequestre` (release par le client), `RegulariserSequestre`
   (libération automatique, remboursement, décision, annulation), `TransmettreReglement`, `ConsulterSequestre`, et deux
   présélections pour la tâche planifiée.
3. **Ouverture à l'acceptation du devis**, dans la même transaction (`AccepterDevisService`) : le montant est figé et
   copié du devis, jamais fourni par le payeur ; une acceptation dont le séquestre ne peut pas s'ouvrir est annulée en
   entier. V23 ouvre un séquestre `PENDING` pour chaque devis déjà accepté (aucun paiement n'a pu avoir lieu).
4. **Encaissement par le seul prestataire de paiement.** `EnregistrerEncaissementUseCase` est appelé par l'adapter de #4
   (webhook vérifié), **aucun endpoint ne l'expose**. Montant reçu = montant du devis, sinon refus
   (`MONTANT_NON_CONFORME`) ; la même confirmation rejouée ne change rien ; un second paiement est refusé
   (`ENCAISSEMENT_EN_DOUBLE`) et c'est à #4 de le rembourser ; un paiement arrivé après l'annulation de la demande est
   enregistré et aussitôt à rembourser. Sans #4, aucun séquestre ne peut atteindre `HELD` : c'est voulu.
5. **[à valider] Libération automatique à la fin du délai de signalement (7 jours après la clôture), pas après 48 h.**
   Le contrat de l'ADR 0002, repris par le propriétaire en commentaire de #5, interdit toute libération automatique
   avant `finDuDelaiDeSignalement()` : un litige ouvert ensuite n'aurait plus rien à bloquer. Le délai de signalement
   vaut 7 jours (#9), donc les 48 h de l'issue ne peuvent jamais s'appliquer. Pour payer plus tôt, il faut raccourcir
   ce délai (`Litige.DELAI_DE_SIGNALEMENT`, qui vaut aussi pour les litiges) ou compter sur la confirmation du client.
6. **[à valider] Qui libère :**
   - le **client**, en confirmant la prestation terminée (`PUT /api/v1/demandes/{id}/sequestre/liberer`), à tout moment
     une fois la demande `TERMINEE`, sans litige en cours ni tranché. C'est la « validation de la prestation » de
     l'issue. C'est un choix de payeur : un litige ouvert ensuite reste possible (il compte pour le Trust Score), mais ne
     déplace plus ces fonds ;
   - la **tâche planifiée**, à la fin du délai de signalement ;
   - la **décision d'un litige**, appliquée par la tâche planifiée.

   Jamais le prestataire. Aucun déblocage manuel par un administrateur : il passe par la décision d'un litige.
7. **[à valider] Remboursement** : intégral si la demande est annulée ; sinon seulement par la décision d'un litige (en
   faveur du client, ou partagée). Les frais du prestataire de paiement (qui les supporte lors d'un remboursement) sont
   à trancher avec #4.
8. **[à valider] Aucune commission.** Le prestataire reçoit 100 % du devis accepté (ou sa part de la décision). Une
   commission demanderait une part Kartier dans la répartition, une colonne de plus et la révision de cet ADR.
9. **Contrat des litiges (ADR 0002) appliqué tel quel** : verrouiller la demande, construire `SituationLitigieuse` sous
   ce verrou, `switch` exhaustif sur son état. `BLOQUE` (OPEN, MEDIATION **et** ARBITRATION) : rien ne bouge, ni
   libération ni remboursement, même délai écoulé ou demande annulée. `DECISION_A_APPLIQUER` : la répartition de
   `DecisionLitige.repartir`, quel que soit l'état de la demande et sans attendre le délai, jamais la libération
   ordinaire. `LIBRE` : règles ordinaires. Le statut du litige n'est jamais modifié par le séquestre.
10. **[à valider] La machine d'états de la demande n'est pas modifiée** : sans prestataire de paiement, exiger un paiement
    avant `EN_COURS` ou `TERMINEE` bloquerait toutes les demandes. #4 décidera s'il faut l'exiger.
11. **Concurrence : verrou de la demande, puis la base arbitre.** Toute écriture d'un séquestre verrouille d'abord sa
    demande (le même verrou que l'ouverture d'un litige), lit le séquestre **après** ce verrou (la demande est trouvée
    par une projection qui ne charge pas le séquestre), puis enregistre par une mise à jour conditionnelle (statut et
    règlement lus). Contraintes d'unicité : un séquestre par demande et par devis, une référence d'encaissement par
    séquestre. Prouvé sur PostgreSQL réel avec une seconde transaction réellement bloquée : deux régularisations
    simultanées ne règlent qu'une fois ; une libération par le client pendant l'ouverture d'un litige échoue (409).
12. **Tâche planifiée** (`PlanificationSequestres`) toutes les 5 minutes (`KARTIER_SEQUESTRE_INTERVALLE`), par lots de 200,
    une transaction par séquestre, l'heure prise **après** le verrou. La présélection SQL retient exactement les
    séquestres que le domaine fait changer (vérifié cas par cas, frontière du délai comprise) : un lot n'est jamais
    occupé par des séquestres sans rien à faire. Idempotente et sûre à plusieurs instances. Une erreur sur un séquestre
    est journalisée et n'empêche pas les suivants.
13. **Règlement transmis par une boîte d'envoi** plutôt qu'un appel au prestataire de paiement sous verrou : la décision
    (statut réglé + ordre `A_TRANSMETTRE`) est validée d'abord ; la transmission suit, par le port
    `ReglementSequestrePort`, que #4 implémentera. Contrat du port : idempotent par identifiant du séquestre ; `Transmis`
    = ordre accepté ; `Indisponible` = rien de transmis, repris au passage suivant. En attendant #4,
    `ReglementSequestreNonConfigure` répond toujours `Indisponible` : l'application démarre sans aucune configuration de
    paiement et aucun ordre n'est noté transmis.
14. **Avis aux parties** (`AvisSequestre`) à l'encaissement et à chaque règlement, au futur (« Kartier vous versera ») tant
    que le prestataire de paiement n'a rien exécuté ; aucun avis pour une annulation sans fonds, ni au client qui vient
    de libérer lui-même.
15. **API** : `GET /api/v1/demandes/{id}/sequestre` (client ou prestataire : statut, parts, règlement, état des litiges,
    date de libération automatique prévue) et `PUT …/sequestre/liberer` (client). Un tiers et une demande inexistante
    reçoivent le même 403 ; un participant sans devis accepté, 404. Les références du prestataire de paiement ne sont
    pas exposées.

## Conséquences

- Tant que #4 n'est pas livré, le séquestre est en sommeil en production : des séquestres `PENDING` s'ouvrent, aucun
  fonds ne peut être détenu. #4 devra : appeler `EnregistrerEncaissementUseCase` depuis son webhook (avec l'identifiant
  du séquestre comme référence de transaction), implémenter `ReglementSequestrePort` (virement au prestataire,
  remboursement de l'encaissement d'origine), traiter les encaissements refusés (montant non conforme, second
  paiement), et ajouter la confirmation d'exécution et l'échec définitif d'un ordre.
- La transmission d'un ordre a lieu dans une transaction sans verrou tenu (seule la mise à jour finale verrouille la
  ligne) : acceptable aux volumes actuels ; à sortir de la transaction si la latence du prestataire de paiement le
  justifie.
- Pas d'historique des transitions d'un séquestre : seule la dernière clôture est datée (un séquestre annulé puis
  remboursé garde la date du remboursement). À rapprocher de #56 si le besoin se confirme.
- Pas de vue d'administration des séquestres ; un administrateur consulte la situation des litiges
  (`/admin/demandes/{id}/dispute-status`).
- Écrans client et prestataire à créer côté `kartier-frontend` et `kartier-mobile`.
