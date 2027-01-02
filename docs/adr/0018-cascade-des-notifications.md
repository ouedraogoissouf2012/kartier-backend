# ADR 0018 : la cascade de notifications push → SMS → WhatsApp

- **Statut** : proposé, 2027-01-02 (#39), à valider par le propriétaire du dépôt (décisions marquées **[à valider]**)
- **Contexte** : lu sur la tête de `main` (`d7a8f41`) :
  - l'issue #39 demande d'« envoyer une notification push, puis un SMS, puis un WhatsApp si la notification n'est pas
    ouverte sous 30 minutes », avec quatre critères : une abstraction `NotificationPort` par canal, un suivi
    d'ouverture, une escalade planifiée et idempotente, et les préférences utilisateur respectées ;
  - `NotificationPort` existait déjà, avec **un seul** canal (`InAppNotificationAdapter`, table `notifications` de
    V11) et une note qui annonçait cette issue : « un canal externe ne pourra pas offrir cette garantie et devra
    passer par un envoi après validation de la transaction — issue #39 » ;
  - `notifications.lue` existait, mais **sans date** : rien ne disait quand une notification avait été ouverte, donc
    rien ne pouvait arrêter une cascade au bon moment ;
  - aucun fournisseur externe n'est intégré : ni push (FCM), ni SMS, ni WhatsApp (#10, ouvert). Le dépôt a déjà un
    précédent pour cette situation : `ReglementSequestreNonConfigure` (#4) ;
  - la planification a aussi son précédent (`PlanificationSequestres`, `PurgePositionsSuivi`, `@EnableScheduling`) ;
  - la spec citée en source par l'issue (`docs/superpowers/specs/2026-03-26-…`) **n'est pas dans le dépôt**.

## Décisions

1. **La cascade part de la planification, pas du use case qui crée la notification.** C'est la réponse à la note de
   `NotificationPort` : une transaction ne rembobine pas un SMS. Deux conséquences assumées :
   - le push n'est plus « immédiat » mais **tenté au premier passage qui suit la création**, soit une minute au plus
     avec l'intervalle par défaut. C'est la contrepartie acceptée ;
   - en échange, l'envoi est **sûr à l'arrêt** : l'état vit en base, donc un processus tué ne perd pas la cascade.

   Alternative écartée : un `TransactionSynchronization` après commit (comme `CoffreFichiersChiffres`). Il aurait
   donné un push instantané, mais un arrêt entre le commit et l'envoi aurait perdu la notification sans trace, et le
   SMS à 30 minutes aurait de toute façon demandé une planification.

2. **Un port par canal, une implémentation par fournisseur.** `CanalNotificationPort` déclare son `canal()` ; le use
   case les reçoit tous et les indexe, en **refusant au démarrage** deux adapters pour un même canal — qui
   enverraient deux fois, ou dont l'un serait ignoré en silence. Sans fournisseur, trois adapters « non configurés »
   répondent toujours `Indisponible`, sur le modèle de `ReglementSequestreNonConfigure` (#4) : l'application démarre
   sans aucune configuration de notification externe.

3. **Les délais dérivent d'un seul nombre [à valider].** `PAS_D_ESCALADE` vaut 30 minutes — celles de l'issue — et les
   barreaux valent 0, 0, un pas, deux pas (in-app, push, SMS, WhatsApp). L'ordre de déclaration **est** l'ordre de la
   cascade, et un test exige que les délais croissent avec lui : un canal inséré au mauvais endroit ferait monter la
   cascade à l'envers.

4. **Une fenêtre d'escalade de 24 heures [à valider].** Au-delà, une notification n'est plus escaladée du tout. Sans
   elle, la mise en service de #39 aurait relancé par SMS **et** par WhatsApp chaque notification non lue depuis des
   mois ; et un arrêt prolongé de la planification produirait la même salve au redémarrage. Large devant le dernier
   barreau (une heure), étroite devant la patience d'un utilisateur.

5. **La boîte de réception n'est pas un canal d'envoi.** `IN_APP` ne s'escalade pas et **ne se refuse pas** : c'est là
   que l'utilisateur retrouve ses notifications, et la refuser lui ferait perdre des messages qu'aucun autre canal ne
   remplace. La règle est dans le domaine, doublée par une contrainte de V29, et l'API ne la propose même pas.

6. **Réserver avant d'envoyer, et non l'inverse.** L'escalade pose d'abord la ligne `(notification, canal)`, puis
   interroge le fournisseur, puis note l'issue. Deux instances de l'application qui escaladent la même notification au
   même instant se départagent sur la clé primaire : celle qui perd **n'envoie rien**.

   Alternative écartée : envoyer puis tracer. Elle aurait survécu à un processus tué entre les deux, mais au prix de
   doublons **routiniers** dès qu'une seconde instance tourne — alors que le cas perdu ici (processus tué entre la
   réservation et l'envoi) est rare, laisse la notification dans la boîte de réception, et n'arrête pas la montée de
   la cascade. Un doublon de SMS agace ; une salve de doublons à chaque passage est un incident.

7. **`INSERT … ON CONFLICT DO NOTHING`, et non une violation rattrapée.** Deux raisons mesurées pendant cette issue :
   - Spring Data décide d'insérer ou de fusionner d'après l'identifiant ; avec une clé composite fournie, il
     **fusionne** — la seconde réservation écrasait silencieusement la première au lieu de buter sur la clé. C'est le
     piège que `DossierKycEntity` évite avec `Persistable` (#8) ;
   - rattraper une violation d'intégrité ne suffit pas : la transaction est alors marquée *rollback-only*, et sa
     validation échoue plus loin (`UnexpectedRollbackException`).

   Une seule instruction, aucune exception, et c'est PostgreSQL qui arbitre.

8. **Une tentative compte, quelle qu'en soit l'issue.** Un canal `Indisponible` n'est pas retenté. Sans cela, un canal
   durablement non configuré — la situation actuelle des trois — serait retenté à chaque passage et **bloquerait** la
   montée de la cascade. Contrepartie : une indisponibilité passagère n'est pas réessayée ; c'est une dette déclarée
   plus bas.

9. **Ce sont les refus qui sont conservés, pas les acceptations.** Un utilisateur qui n'a jamais rien réglé n'a
   **aucune ligne** et accepte tout ; un canal ajouté plus tard est accepté sans qu'il revienne dans ses réglages.
   L'inverse aurait privé tous les comptes existants de chaque nouveau canal. Il n'y a donc pas de table
   « préférences » parente : l'absence de ligne est le réglage par défaut.

10. **Seuls les canaux cités par la requête changent.** Un client qui ne connaît pas encore un canal ne l'écrase pas
    en réglant les autres. L'API rend en revanche **tous** les canaux, chacun avec son libellé, son état et son délai :
    l'écran des réglages s'affiche sans connaître la liste ni la règle de la cascade.

11. **L'ouverture est datée par l'horloge de l'application, pas par `NOW()`.** Comme partout ailleurs dans le dépôt :
    la réponse HTTP et la ligne relue portent la même valeur. La contrainte `ck_notification_lue` de V29 refuse le
    drapeau sans sa date, et inversement.

12. **Le message transmis à un canal ne porte ni numéro ni jeton d'appareil** : seulement l'identifiant du
    destinataire, son titre et son corps. C'est à l'adapter du fournisseur d'aller chercher les coordonnées, et elles
    ne traversent pas la couche application. La colonne `detail` de la trace ne contient que la référence du
    fournisseur ou sa raison d'indisponibilité, jamais une coordonnée.

## Conséquences

- **Aucun message n'est envoyé aujourd'hui.** Les trois canaux répondent `Indisponible` : la cascade monte, se trace
  et s'arrête, mais rien ne part. C'est voulu — la machinerie est complète et vérifiée, les fournisseurs viendront
  (#10 pour WhatsApp). L'issue reste donc « tenue » au sens de ses quatre critères, et observable : la table
  `notification_envois` montre exactement ce qui aurait été envoyé, quand et à qui.
- **Une indisponibilité passagère n'est pas réessayée** (décision 8). Une reprise demanderait un budget de tentatives
  et un délai d'attente entre elles, donc deux réglages de plus et une fenêtre de retard ; à faire quand un vrai
  fournisseur existera, et à mesurer sur ses codes d'erreur plutôt que d'après une hypothèse. **Dette déclarée.**
- **Un processus tué entre la réservation et l'envoi perd ce message-là** (décision 6) : la ligne reste avec une issue
  vide, ce qui la rend reconnaissable. Rien ne la reprend aujourd'hui. **Dette déclarée**, à traiter avec la reprise
  ci-dessus.
- **Lire sa boîte marque tout lu d'un coup** (`PUT /notifications/lire-toutes`, antérieur à cette issue) : ouvrir une
  seule notification arrête donc la cascade de **toutes** les autres. C'est conforme au critère « suivi d'ouverture »
  — l'utilisateur a bien vu sa boîte — mais une ouverture par notification serait plus fine. À faire le jour où le
  client saura distinguer les deux gestes.
- **Le coût par passage est borné** : une requête pour la file (servie par un index partiel sur les non lues), puis
  trois requêtes par notification escaladée. Le lot par défaut (200) borne un passage, quel que soit le retard.
- **La planification tourne dans chaque instance.** Elle est sûre à plusieurs (décision 6), mais elles lisent toutes
  la même file : à grande échelle, il faudra soit une élection, soit un `SKIP LOCKED`. Pas un problème à l'échelle
  actuelle ; noté pour ne pas le découvrir plus tard.
