# ADR 0010 : révocation des sessions des comptes désactivés (état du compte relu à chaque requête, version des jetons)

- **Statut** : proposé, 2026-12-26 (#29), à valider par le propriétaire du dépôt (décisions marquées **[à valider]**)
- **Contexte** : `JwtAuthenticationFilter` croyait le jeton (24 h, `application.yml`) : il en lisait le rôle et ne consultait
  jamais l'état du compte. Constaté à l'exécution (e2e des PR frontend #38 et backend #24) et reproduit sur le jar de `main`
  (`2e83d8a`, e2e de #29) : après `PUT /admin/users/{id}/toggle-actif`, le jeton déjà émis restait accepté partout (profil,
  demandes, notifications, conversations, recherche, modification du profil), sauf sur les deux créations qui relisent le
  compte depuis #24 (ADR 0007). En temps réel, le CONNECT STOMP n'était authentifié que par le jeton, et une session déjà
  abonnée continuait de recevoir les positions et les messages diffusés après la désactivation. La connexion d'un compte
  désactivé répondait 401 « Email ou mot de passe incorrect », ce qui est faux pour son titulaire.

## Options comparées

Coûts mesurés sur le jar (e2e de #29, `tmp-back/issue-29`, `mesure.py`) : 2 000 requêtes `GET /api/v1/users/me` sur une
connexion HTTP gardée ouverte, après 300 requêtes d'échauffement ; deux tours sur le jar de `main`, cinq (trois e2e ; deux
autres tours perdus à une chute de WSL) sur celui de la branche ; même poste, même PostgreSQL 15 jetable, même compte.

| Mesure (par requête `GET /users/me`) | `main` (2e83d8a) | branche (#29) |
|---|---|---|
| Transactions validées (`pg_stat_database`) | 1,00 | 2,00 |
| Parcours de la table `users` (`pg_stat_user_tables`) | 1 | 2 |
| Instructions SQL ajoutées (journal de PostgreSQL) | — | `BEGIN READ ONLY` ; `select actif, role, version_jetons from users where id = $1` ; `COMMIT` |
| Latence médiane, par tour de 2 000 requêtes (ms) | 18,8 ; 18,0 | 21,4 ; 17,9 ; 16,9 ; 22,1 ; 20,7 |
| Latence p90 (ms) | 43,6 ; 42,0 | 45,3 ; 22,8 ; 40,3 ; 59,4 ; 59,7 |

- **Côté base, le coût est exact** : une transaction en lecture seule et une lecture par clé primaire de plus par requête. Sur
  une table de 100 000 comptes (paramètre lié, comme l'application) : `Index Scan using users_pkey`, 4 pages lues en
  mémoire, 0,03 à 0,06 ms d'exécution (0,6 à 0,8 ms au premier appel, plan à froid ; deux e2e). Les IT qui comptent les
  instructions préparées par requête (heatmap, cohortes, surge, statistiques, recherche) en voient exactement une de plus.
- **La latence ajoutée n'est pas mesurable sur ce poste** : les médianes de la branche (16,9 à 22,1 ms) encadrent celles de
  `main` (18,0 et 18,8 ms) et le p90 varie du simple au double d'un tour à l'autre (mémoire saturée, base jointe à travers
  le relais réseau de WSL). La borne raisonnable est le coût d'un aller-retour supplémentaire vers la base (le `BEGIN` part
  avec la lecture), soit une fraction de milliseconde sur un réseau local de serveur.

| Option | Coût par requête authentifiée | Délai de révocation | Plusieurs instances | Réactivation |
|---|---|---|---|---|
| **A. Relecture en base à chaque requête, sans cache (retenue)** | une lecture par clé primaire et une transaction en lecture seule (mesuré ci-dessus) | nul : la requête suivante | exact : la base est commune | sans résurrection, grâce à la version des jetons |
| B. A avec un cache court et borné (Caffeine, durée *t*) | quasi nul sur un succès de cache (coût de `main`) | jusqu'à *t* ; nul sur la seule instance qui désactive (invalidation locale) | jusqu'à *t*, sauf bus d'invalidation (Redis…) à exploiter | idem A |
| C. Liste de révocation des jetons (`jti`) | une lecture par requête, comme A | nul | exact | sans objet |
| D. Jetons d'accès courts (5 à 15 min) et jeton de rafraîchissement | nul | durée du jeton d'accès | exact à cette durée près | sans objet |

- **B** n'apporte qu'un gain borné par le coût mesuré de A, au prix d'une fenêtre où un compte désactivé agit encore (le
  critère de l'issue, « désactivation → requête suivante refusée », ne tiendrait que sur l'instance qui désactive), d'une
  dépendance, et d'un mécanisme d'invalidation entre instances. Le port `LireEtatComptePort` permet d'ajouter ce cache plus
  tard, en décorateur, si une mesure de charge le justifie, sans toucher à la règle.
- **C** suppose d'enregistrer chaque jeton émis (ou de lister ceux d'un compte) pour pouvoir les révoquer, et coûte une
  lecture par requête comme A : plus de stockage, aucun gain.
- **D** change les deux clients (flux de rafraîchissement) et laisse une fenêtre ; il reste compatible avec A plus tard.

## Décisions

1. **L'état du compte est relu à chaque requête authentifiée, sans cache [à valider]** (`VerifierSessionUseCase`, une seule
   ligne par sa clé primaire : `actif`, `role`, `version_jetons`, sans charger l'entité). Le jeton n'est plus cru que pour
   sa signature et son expiration (`JwtAdapter.lire`) ; tout le reste est relu.
2. **Version des jetons** (V25, `users.version_jetons`, revendication `ver` du jeton) **[à valider]**. Toute activation ou
   désactivation l'incrémente (`User.basculerActivation`), la réactivation de l'amorçage aussi (`User.reactiver` : les jetons
   émis avec l'ancien mot de passe ne servent plus). **Réactiver un compte ne fait donc pas revivre ses anciens jetons** :
   son titulaire se reconnecte. Une version plutôt qu'une date de révocation comparée à `iat` : `iat` est à la seconde, et
   dépend de l'horloge de l'instance qui émet ; la version est exacte et ne dépend d'aucune horloge. Une désactivation
   faite en SQL, hors application, est refusée dès la requête suivante (l'activation est relue) mais n'avance pas la
   version : réactivé aussi en SQL, le compte retrouverait ses jetons de moins de 24 h. La réactivation par l'API avance la
   version et les révoque.
3. **Un jeton doit décrire le compte** : même rôle et même version qu'en base, sinon il est révoqué **[à valider]**. Aucun
   endpoint ne change un rôle (ADR 0007) : un rôle changé en base révoque les jetons, et un futur endpoint de changement de
   rôle devra avancer la version. Un compte inconnu révoque le jeton de la même façon.
4. **Les jetons émis avant ce déploiement** (sans `ver`) **sont refusés : chacun se reconnecte une fois [à valider]**.
   Les accepter comme « version 0 » aurait laissé revivre, pendant 24 h, les jetons des comptes désactivés puis réactivés
   avant le déploiement, et gardé une branche de compatibilité dans le code.
5. **Réponses, dans le contrat des erreurs (ADR 0009)** :
   - compte désactivé : **403 `COMPTE_DESACTIVE`** « Compte désactivé », code existant que les clients traitent par une
     déconnexion. L'activation est contrôlée en premier : un jeton périmé d'un compte désactivé reçoit ce motif, pas une
     invitation à se reconnecter qui échouerait ;
   - jeton qui ne décrit plus le compte (autre version, autre rôle, compte inconnu, jeton antérieur) : **401
     `SESSION_REVOQUEE`** « Session révoquée : veuillez vous reconnecter », avec `WWW-Authenticate: Bearer
     error="invalid_token"` (RFC 6750 §3.1). Nouvelle famille 401, `AuthentificationRefuseeException`, dont
     `InvalidCredentialsException` fait désormais partie : un seul gestionnaire pour toute authentification refusée.
6. **Le refus n'est rendu que sur un endpoint protégé** : le filtre laisse la requête anonyme et retient le refus ; le point
   d'entrée de Spring Security (`PointEntreeAuthentification`) le traduit par le gestionnaire central, avec le code et
   l'identifiant de corrélation. Un endpoint public (connexion, inscription, documentation) reste accessible avec un jeton
   refusé dans l'en-tête : les deux clients joignent le jeton enregistré à **toutes** leurs requêtes, connexion comprise
   (`jwt.interceptor.ts`, `api_client.dart`, vérifié sur leurs `main`) ; refuser là aurait empêché un compte réactivé de se
   reconnecter tant que le client n'a pas effacé son jeton.
7. **#90 n'est pas traité** : sans jeton, ou avec un jeton illisible ou expiré, la réponse reste un 403 sans corps. Le point
   d'entrée ajouté est l'endroit où #90 se réglera (il délègue aujourd'hui ce cas à `Http403ForbiddenEntryPoint`).
8. **Une panne pendant la vérification est une erreur interne** (500 journalisé, ADR 0009), jamais une requête
   authentifiée faute d'avoir pu vérifier.
9. **Connexion d'un compte désactivé : 403 `COMPTE_DESACTIVE`, seulement après la vérification du mot de passe [à valider]**
   (avant : 401 `IDENTIFIANTS_INVALIDES`). Qui ne connaît pas le mot de passe reçoit toujours 401 et n'apprend rien de
   l'état du compte.
10. **Temps réel (STOMP)** : le CONNECT est soumis à la même vérification ; chaque SUBSCRIBE et SEND d'une session revérifie
    en base les revendications de son jeton (gardées dans le principal de la session). Après la validation d'une
    désactivation, les sessions ouvertes par le compte reçoivent une trame ERROR (« Compte désactivé »,
    `code: COMPTE_DESACTIVE`) et sont fermées par Spring ; le broker oublie leurs abonnements. Toute trame refusée par un
    refus du domaine reçoit désormais son message et son code (`ErreursStomp`) au lieu du texte de l'enveloppe de Spring
    (« Failed to send message to … »). Les sessions fermées sont celles du registre de l'instance qui désactive : le broker
    simple, déjà propre à chaque instance, l'impose aujourd'hui ; avec un relais de broker, il faudra diffuser la fermeture
    (le SUBSCRIBE et la reconnexion, relus en base, restent refusés partout).
11. **Écritures concurrentes d'un utilisateur** : `UserEntity` est en `@DynamicUpdate`. La fusion de l'entité entière
    (`UpdateUserPort`) réécrivait toutes les colonnes lues au début de la transaction : une modification de profil qui
    chevauchait une désactivation remettait `actif` à vrai et la version à l'ancienne, et les jetons révoqués revivaient
    (reproduit sur `main` par `DesactivationConcurrenteIT`) ; un utilisateur pouvait ainsi défaire sa désactivation en
    envoyant des `PUT /users/me` en continu. Une mise à jour n'écrit plus que les colonnes que le use case a changées.

## Conséquences pour les clients

- **Une reconnexion pour tous au déploiement** (décision 4).
- **Web** : aucune gestion globale du 401 ni du 403 aujourd'hui. À adapter : `SESSION_REVOQUEE` (401) et `COMPTE_DESACTIVE`
  (403) doivent effacer le jeton et ramener à la connexion ; la page de connexion n'affiche un message que pour 401
  (« Email ou mot de passe incorrect ») et afficherait « Une erreur est survenue » pour un compte désactivé : lire `code`.
- **Mobile** : 401 donne déjà « Session expirée. Veuillez vous reconnecter. » (`UnauthorizedFailure`) ; 403 donne
  `ForbiddenFailure`. La connexion classe l'erreur par son texte (dette #30) : un compte désactivé tomberait en « inconnue ».
  Une trame ERROR STOMP porte désormais `message` et `code`.

## Hors de cette décision

- **#90** (requête sans jeton : 403 sans corps au lieu de 401) : inchangé, voir décision 7.
- **Durée des jetons** (24 h) et jeton de rafraîchissement : option D, à décider avec les clients.
- **Limitation des tentatives de connexion** : #35.
