# ADR 0012 : lectures sans N+1, noms liés lus par la même instruction SQL

- **Statut** : proposé, 2026-12-26 (#31), à valider par le propriétaire du dépôt (décisions marquées **[à valider]**)
- **Contexte** : les entités JPA du dépôt n'ont **aucune association** (`@ManyToOne`…) : une demande, une conversation, un
  message, une évaluation portent l'identifiant des comptes concernés, et le domaine porte leurs **noms** pour l'affichage
  (`Demande.clientNom`, `Conversation.prestataireNom`, `Message.auteurNom`, `Evaluation.evaluateurNom`). Les adapters lisaient
  ces noms **un par un** (`userRepository.findById` pour chaque élément) : N+1 sur les listes, et deux lectures de plus à
  chaque chargement d'une demande, y compris à chaque position GPS publiée (#63). Mesuré sur `main` (2e83d8a), par requête
  HTTP, avec 4 puis 8 éléments ayant chacun un interlocuteur distinct (`RequetesParListeParcoursIT`) :

| Endpoint | N = 4 | 2N = 8 |
|---|---|---|
| `GET /demandes/mes-demandes`, `GET /demandes/recues`, `GET /chat/conversations` | 6 | 10 (N + 2) |
| `GET /users/{id}/profile` | 9 | 13 (N + 5) |
| `GET /chat/conversations/{id}/messages` (deux auteurs au plus) | 4 | 4 |
| `GET /demandes/{id}/devis` (chargement de la demande) | 4 | 4 |

  La croissance suit le nombre d'interlocuteurs **distincts** : dans la transaction du use case (et, au-delà, dans le
  contexte de persistance ouvert pour toute la requête par `spring.jpa.open-in-view`, #69), le cache de premier niveau
  servait un même compte une seule fois. Sans lui, c'était 1 + 2N.

## Décisions

1. **Les noms sont lus par la même instruction que la ligne, par des sous-requêtes scalaires** sur la clé primaire de
   `users`, dans une sélection commune à toutes les lectures de l'adapter (`DemandeJpaRepository.AVEC_NOMS`,
   `ConversationJpaRepository.AVEC_NOMS`, `MessageJpaRepository.AVEC_AUTEUR`, `EvaluationJpaRepository.findReveleesRecues`) :
   ```
   SELECT new ….DemandeAvecNoms(d,
       (SELECT c.nom FROM UserEntity c WHERE c.id = d.clientId),
       (SELECT p.nom FROM UserEntity p WHERE p.id = d.prestataireId))
   FROM DemandeEntity d
   ```
   Des sous-requêtes plutôt que des jointures, pour deux raisons :
   - la clause `FROM` reste la seule table lue : le chargement verrouillé (#7, #5) reste **une** instruction,
     `select …, (select ue1_0.nom …), (select ue2_0.nom …) from demandes de1_0 where de1_0.id=? for no key update` (même mode
     de verrou que sur `main`), qui ne verrouille que la ligne de la demande, jamais celles des comptes dont on lit le nom
     (mesuré : `DemandePersistenceAdapterIT.verrouSurLaSeuleDemande`, sondes `FOR UPDATE NOWAIT` depuis une autre connexion).
     Avec des jointures, Hibernate 6.4 bascule en **verrouillage différé** (*follow-on locking*) : il lit la demande et les
     comptes sans verrou, puis émet `select id from demandes where id=? for update`. Deux instructions, et surtout un état lu
     **avant** le verrou, ce qui défait « verrouiller, puis lire » (mesuré : mutant M11 de la PR, tué par
     `DemandePersistenceAdapterIT`) ;
   - les gardes de structure existantes restent vraies sans exception : la lecture des évaluations du profil garde sa clause
     `FROM EvaluationEntity e WHERE e.evalueId = :evalueId AND e.revealedAt <= :instant` (`EvaluationJpaRepositoryRequetesTest`,
     filtre de révélation #7).

   Le coût côté PostgreSQL est celui d'une jointure par boucle imbriquée : deux lectures d'index de clé primaire par ligne,
   dans la même instruction. Les listes ne sont pas encore paginées (#32).

2. **Projection : un record par lecture** (`DemandeAvecNoms`, `ConversationAvecNoms`, `MessageAvecAuteur`,
   `EvaluationAvecEvaluateur`), construit par `SELECT new`, qui porte l'**entité** et les noms. L'entité reste gérée par le
   contexte de persistance : une demande chargée verrouillée puis enregistrée dans la même transaction n'est pas relue
   (le chargement et l'`UPDATE`, deux instructions, mesuré).

3. **[à valider] `SaveDemandePort.save` rend les noms de la demande reçue, sans relire les comptes.** Les noms ne sont pas des
   colonnes de `demandes` : le changement de statut les tient du chargement verrouillé, la création des comptes qu'elle relit
   déjà pour ses contrôles (#24, `CreateDemandeService`). C'était déjà le contrat du substitut en mémoire
   (`InMemoryDemandeStore`) et celui de `ConversationPort.save`.

4. **Ni association JPA ni `@EntityGraph`.** Ajouter `@ManyToOne` aux entités changerait leur modèle (et ce que `save`
   fusionne) pour lire un nom ; un `JOIN FETCH` chargerait la ligne entière du compte (empreinte du mot de passe comprise)
   et, sous verrou, provoquerait le même verrouillage différé que les jointures. Les lectures par lot déjà en place (recherche classée #13 : une requête par source pour tous les
   prestataires) restent la forme à suivre quand il faut plus qu'un nom.

5. **Le nombre d'instructions est fixé par les tests**, à deux niveaux :
   - IT d'adapter (`DemandePersistenceAdapterIT`, `ConversationPersistenceAdapterIT`, `ProfilePersistenceAdapterIT`) : nombre
     **exact** d'instructions préparées par Hibernate (`Statistics#getPrepareStatementCount`) pour chaque lecture, dans une
     transaction comme celle d'un use case, sur PostgreSQL réel ;
   - IT de parcours (`RequetesParListeParcoursIT`) : chaque endpoint de liste lu avec N puis 2N éléments ; le nombre
     d'instructions doit être **identique**. Seule la constance y est exigée, pas le nombre exact : celui-ci inclut ce que fait
     la sécurité pour chaque requête (la vérification de session de #29 y ajoute une instruction).

   **Règle pour la suite** : une nouvelle liste ne lit rien élément par élément ; elle entre dans `RequetesParListeParcoursIT`.

## Conséquences

- Après correction (même mesure) : listes des demandes et des conversations à **1** instruction quel que soit N ; profil à
  **5** ; messages et devis d'une demande à **2** ; chargement d'une demande, verrouillé ou non, à **1** (au lieu de 3) ; la
  création d'une demande ne relit plus de compte après l'insertion. Les réponses JSON sont identiques à celles de `main`
  (e2e sur les deux jars, mêmes données).
- `ConversationPort.findAuteurNom` (envoi d'un message) lit désormais le compte en base : il était servi par le cache de
  premier niveau, rempli par la lecture des noms de la conversation. L'envoi d'un message reste moins coûteux qu'avant
  (une lecture de compte au lieu de deux). Le nom de l'auteur pourrait être tiré de la conversation déjà lue ; hors du
  périmètre de #31.
- Aucune correction ne dépend de `spring.jpa.open-in-view` (#69) : les IT d'adapters mesurent sans lui.
- Non traité ici : le dernier message des conversations reste `null` (#61) ; les listes ne sont pas paginées (#32).
