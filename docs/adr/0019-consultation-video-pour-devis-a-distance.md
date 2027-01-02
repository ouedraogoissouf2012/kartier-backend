# ADR 0019 : la consultation vidéo pour devis à distance

- **Statut** : proposé, 2027-01-02 (#40), à valider par le propriétaire du dépôt (décisions marquées **[à valider]**)
- **Contexte** : lu sur la tête de `main` (`88c5685`) :
  - l'issue #40 demande une « consultation vidéo — signalisation backend pour devis à distance », avec trois
    critères : un **choix technique documenté** (« WebRTC + signalisation STOMP ou fournisseur tiers »), « seuls
    client et prestataire de la demande peuvent rejoindre », et un « journal des sessions » ;
  - son prérequis #22 (« vérifier l'appartenance à la conversation ») est **fermé** : le contrôle d'appartenance
    existe, et avec lui `AutorisationStompInterceptor` ;
  - cet intercepteur **refuse toute trame `SEND`**, par invariant documenté : « Aucun `@MessageMapping` n'existe, et
    un SEND vers `/topic/…` serait diffusé tel quel par le broker à tous les abonnés, sans passer par l'API REST » ;
  - deux destinations STOMP existent déjà, avec la même forme : `/topic/conversation.{uuid}` (#22) et
    `/topic/tracking.{uuid}` (#11, `DestinationSuivi`), chacune en liste blanche avec son propre use case d'accès ;
  - `Demande#participant(UUID)` rend `CLIENT` ou `PRESTATAIRE`, avec cette règle : « si la même personne est à la fois
    client et prestataire, seuls les droits du client lui sont reconnus » (moindre privilège, #21) ;
  - `OuvrirLitigeService` (#9) a le précédent d'un verrou sur la demande (`SELECT … FOR UPDATE`) pour garantir
    « au plus un litige vivant par demande » ;
  - la spec citée en source par l'issue (`docs/superpowers/specs/2026-03-26-…`) **n'est pas dans le dépôt**.

## Décisions

1. **WebRTC pair-à-pair, signalisation par l'API REST, diffusion par STOMP.** Le premier critère de l'issue proposait
   « signalisation STOMP », c'est-à-dire un `SEND` du client vers le serveur. Le dépôt les refuse tous, et la raison
   écrite dans `AutorisationStompInterceptor` vaut exactement ici : un `SEND` vers `/topic/…` serait rediffusé tel
   quel par le broker, sans qu'aucun contrôle d'appartenance ni d'état ne s'exécute. Plutôt que d'affaiblir cet
   invariant pour une fonctionnalité, la signalisation **monte** par `POST /api/v1/consultations-video/{id}/signaux`
   — donc par un use case qui vérifie tout — et **descend** par STOMP sur `/topic/video.{sessionId}`. Le coût est un
   aller-retour HTTP par candidat ICE ; une négociation en compte une poignée.

2. **Aucun fournisseur tiers.** Le média ne transite pas par Kartier : les deux navigateurs se parlent directement.
   Un fournisseur (Twilio, Daily, Agora) hébergerait l'appel, donc la voix et l'image de deux personnes, et ajouterait
   un contrat, un coût par minute et une dépendance à une région. C'est une décision plus lourde que ce que cette
   issue porte, et rien n'oblige à la prendre pour livrer le devis à distance. **[à valider]** — si la qualité des
   connexions à Abidjan impose un relais TURN, il s'ajoutera sans changer la signalisation, car WebRTC le prévoit.

3. **Le serveur ne lit jamais le contenu d'un signal.** `SignalVideo` est un type et une chaîne opaque. Le serveur ne
   parse ni le SDP, ni les candidats ICE : il vérifie l'émetteur, l'état de la session et la taille, puis relaie. Ne
   pas parser est un choix de sécurité autant que de simplicité — rien à analyser, donc rien à exploiter.

4. **Le contenu est borné à 16 000 caractères.** Sans borne, le relais serait un canal de transfert entre deux
   utilisateurs, que l'API rediffuserait ensuite par WebSocket. La borne est large devant une offre SDP complète
   (quelques kilooctets) et étroite devant un transfert de fichier ; un test l'exige au moins égale à 8 000.

5. **Aucun signal n'est journalisé ni enregistré.** Une offre SDP et des candidats ICE portent les adresses IP des
   deux appareils, donc des données personnelles. Le journal des sessions — troisième critère de l'issue — garde qui a
   proposé, qui a répondu, quand et combien de temps ; la négociation, jamais. Conséquence assumée : un signal perdu
   par le broker est définitivement perdu, et c'est au client de reprendre l'appel.

6. **L'appartenance est tranchée dans le domaine, avant l'état.** `SessionVideo` refuse un tiers avant d'examiner
   son statut, comme `Demande#changerStatut` (#21) : un étranger reçoit le même 403 qu'un participant dont l'état ne
   permet pas l'action, donc l'API ne lui apprend ni l'existence de la session, ni qui y participe. Une session ou une
   demande inexistante donne ce même 403 (anti-énumération, ADR 0007).

7. **Une demande dont le client est aussi le prestataire n'ouvre pas de consultation.** `Demande#participant` ne lui
   reconnaît que les droits du client, donc « l'autre » partie serait l'appelant lui-même. Le use case refuse en 409
   (`AUCUN_AUTRE_PARTICIPANT_A_CONSULTER`), comme pour une demande sans prestataire assigné — sinon le domaine
   lèverait une erreur technique, c'est-à-dire un 500.

8. **Une proposition sans réponse expire après 2 minutes, et l'expiration n'est pas un état enregistré.** Elle se
   déduit des dates (`SessionVideo#expiree`), comme le délai d'une nouvelle demande de badge (#38). Un état de plus
   exigerait une tâche planifiée pour l'écrire, pour un résultat identique : une proposition expirée n'a rien changé,
   elle libère simplement la demande. Sans ce délai, un participant verrait « appel en cours » des heures plus tard,
   et aucune autre consultation ne pourrait s'ouvrir.

9. **« Une seule consultation vivante par demande » est tenue par un verrou, pas par un index.** Le prédicat dépend de
   l'heure courante, qu'aucun index ne connaît. `OuvrirSessionVideoService` verrouille donc la demande
   (`SELECT … FOR UPDATE`), comme `OuvrirLitigeService` (#9) : deux ouvertures simultanées s'exécutent l'une après
   l'autre, et la seconde voit la session de la première. V30 garde la part exprimable en SQL — **au plus une session
   `EN_COURS` par demande**, une session rejointe n'expirant jamais. Un index sur tous les statuts non clos aurait été
   pire qu'utile : il interdirait d'ouvrir une consultation tant qu'une proposition expirée traîne, alors que le
   domaine la considère morte.

10. **Chaque transition est une écriture conditionnelle sur le statut lu.** Deux « rejoindre » simultanés, ou un
    « raccrocher » concurrent d'un « décliner », n'en retiennent qu'un : le second reçoit 409
    (`MODIFICATION_CONCURRENTE`) plutôt que d'écraser le premier. Vérifié sur PostgreSQL avec la seconde transaction
    réellement bloquée sur le verrou de la première (`SessionVideoPersistenceAdapterIT`).

11. **Raccrocher est une transition, pas un signal.** `DELETE /api/v1/consultations-video/{id}` plutôt qu'un signal
    « bye » : c'est cette action qui clôt la ligne du journal et en fixe la durée. Un signal ne laisserait aucune
    trace, et la session resterait « en cours » sans durée.

12. **Une destination STOMP par session, et les deux participants y sont abonnés.** Une demande peut avoir plusieurs
    consultations dans le temps ; un abonné à l'une n'a pas à recevoir les signaux d'une autre. Les deux participants
    partageant la destination, chacun reçoit aussi ses propres signaux : `SignalVideoMessage` porte donc
    `emetteurId`, que le client compare au sien pour les ignorer. Une destination par participant aurait évité cet
    écho, au prix d'une mécanique d'abonnements nominatifs (`/user/queue/…`) que l'API n'a pas.

13. **L'écoute ne dépend pas de l'état de la session.** Un participant s'abonne **avant** de répondre, et reste
    abonné après la fin pour recevoir l'annonce de clôture. C'est la circulation des signaux, contrôlée à chaque
    relais, qui dépend de l'état — pas l'abonnement. Sans cela, un participant raccrocherait sans jamais apprendre que
    l'autre a raccroché.

14. **Tout est diffusé après la validation de la transaction.** Un signal dont le contrôle d'accès échoue, ou une
    transition annulée, ne sont jamais diffusés (même règle que `DiffuserPositionPort`, #11). Un échec du broker
    *après* la validation est journalisé — sans le contenu du signal — et n'est pas propagé : l'état de la session est
    enregistré, les participants le retrouvent par `GET`.

15. **Une notification in-app à l'invité, et à lui seul.** L'invité peut ne pas être devant son écran : il est
    prévenu, avec le délai d'expiration. L'initiateur, lui, attend devant le sien — la diffusion STOMP le renseigne,
    et une notification de plus ne ferait qu'encombrer sa boîte.

## Conséquences

- **Le client doit implémenter WebRTC.** L'API ne fournit que la signalisation : le front et le mobile ouvrent les
  flux, créent l'offre et la réponse, et gèrent les candidats ICE. C'est la partie la plus lourde, et elle n'est pas
  dans cette issue.
- **Aucun serveur TURN n'est fourni.** Deux pairs derrière des NAT symétriques ne se joindront pas. Si cela se
  constate à l'usage, un TURN s'ajoute sans toucher à la signalisation. **[à valider]**
- **La cascade de notifications (#39) s'applique à l'invitation.** Une invitation non lue escaladera en push, SMS puis
  WhatsApp au bout de 30 minutes — bien après l'expiration de la proposition, donc l'invité recevra un SMS pour un
  appel déjà expiré. Ce n'est pas corrigé ici : la cascade ne sait pas qu'une notification est devenue sans objet.
  **Dette déclarée** — à traiter quand les canaux externes seront réellement branchés (#10).
- **Le badge de certification (#38) et le journal des consultations ne se croisent pas.** Un prestataire qui refuse
  toutes les consultations n'en est pas pénalisé. C'est un choix : le journal est là pour les deux participants, pas
  pour noter le prestataire.
- **Une session n'est jamais purgée.** Le journal grandit avec les demandes, et disparaît avec elles (`ON DELETE
  CASCADE`). Une demande ayant au plus quelques consultations, aucune purge n'est prévue.
- **Deux appels sur deux demandes différentes restent possibles en parallèle.** L'unicité est par demande, pas par
  personne. Un prestataire pourrait théoriquement être dans deux consultations à la fois ; son navigateur ne le lui
  permettra pas, et le serveur n'a pas à en décider.
