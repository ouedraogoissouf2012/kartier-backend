# ADR 0015 : profils dev et prod obligatoires, une liste d'origines navigateur pour le CORS et le WebSocket

- **Statut** : proposé, 2026-12-26 (#34), à valider par le propriétaire du dépôt (décisions marquées **[à valider]**)
- **Contexte** : lu sur la tête de #102 (`eada7fc`) :
  - `application.yml` imposait `spring.profiles.active: dev` et `com.kartier: DEBUG` ; aucun fichier de profil n'existait :
    un déploiement tournait forcément « en dev », journaux DEBUG compris ;
  - les origines du CORS de l'API étaient écrites en dur dans `SecurityConfig` (`http://localhost:4200`,
    `http://localhost:3000`) : le client web de production aurait été bloqué, sans aucun moyen de le corriger par la
    configuration ;
  - le WebSocket lisait déjà ses origines dans `KARTIER_WS_ORIGINES` (#22), mais avec ses propres règles (motifs
    `setAllowedOriginPatterns`, contrôle de `*` et de la liste vide dans `WebSocketConfig`) : deux listes, deux façons de
    les comparer, pour le même client web ;
  - la documentation de l'API (`/v3/api-docs`, `/swagger-ui.html`) était publique partout.

## Décisions

1. **Un profil explicite, `dev` ou `prod`, sinon refus de démarrer [à valider].** `application.yml` n'impose plus aucun
   profil ; `SPRING_PROFILES_ACTIVE` choisit. `VerificationProfil` (`EnvironmentPostProcessor`, juste après la lecture de la
   configuration) refuse le démarrage si ni `dev` ni `prod` n'est actif, ou si les deux le sont, avec un message qui dit
   quoi définir. Autres profils permis en plus. Alternative écartée : `spring.profiles.default: dev` (« dev par défaut »).
   Elle est commode sur un poste, mais un déploiement qui oublie la variable démarrerait sans bruit avec les réglages du
   développement (journaux DEBUG, documentation de l'API publiée, base locale par défaut) : l'erreur la plus probable
   deviendrait silencieuse. Le refus la rend immédiate, et ne coûte qu'une variable sur un poste
   (`SPRING_PROFILES_ACTIVE=dev`, documentée dans `docs/configuration.md`). Le contrôle a lieu avant la création des beans :
   sinon une erreur causée par l'absence de profil (aucune origine) masquerait la vraie.
2. **`application.yml` neutre** : réglages communs seulement, sans valeur propre au développement ni secret. Les valeurs
   locales (origines `http://localhost:4200,http://localhost:3000`, base `jdbc:postgresql://localhost:5432/kartier_db` et
   utilisateur `postgres`) ne sont plus que dans `application-dev.yml`. En production, `DB_URL` et `DB_USERNAME` deviennent
   donc obligatoires (une base locale supposée n'a pas de sens sur un serveur).
3. **Une seule liste d'origines navigateur, typée et validée au démarrage** : `kartier.cors.origines-autorisees`
   (`OriginesNavigateur`, `@ConfigurationProperties` + `@Validated`), lue par le CORS de l'API (`SecurityConfig`) ET par la
   poignée de main du WebSocket (`WebSocketConfig`), comparée **à l'identique** dans les deux cas (`setAllowedOrigins` ; plus
   de motifs pour le WebSocket). Refusés au démarrage, chaque origine fautive citée avec la règle enfreinte :
   liste vide, joker, valeur qui n'est pas une origine `http(s)://hôte[:port]` (dont `null`), origine qui ne s'écrit pas
   comme le navigateur l'envoie (majuscules, chemin, barre oblique finale, port par défaut : elle ne correspondrait à
   aucune requête ; le message donne la forme à écrire). Une règle de forme unique plutôt qu'une normalisation silencieuse :
   ce qui est écrit dans la configuration est exactement ce qui est comparé.
4. **Variable `KARTIER_CORS_ORIGINES`, repli sur `KARTIER_WS_ORIGINES` [à valider].** Le nouveau nom dit ce qu'elle règle
   (le CORS, et le WebSocket avec). L'ancien reste lu quand le nouveau est absent (`${KARTIER_CORS_ORIGINES:${KARTIER_WS_ORIGINES:}}`),
   pour ne casser aucun environnement qui l'aurait définie (#22 demandait de la définir en production), et s'applique alors
   aussi au CORS : c'est la même liste de clients web. Même motif que le repli prévu par #70 pour `DB_*` et `JWT_SECRET`.
   Pas d'avertissement au démarrage : dette déclarée ci-dessous.
5. **`https://` seulement en production** : `kartier.cors.exiger-https` (vrai par défaut, faux dans `application-dev.yml`,
   explicitement vrai dans `application-prod.yml`). Une page servie en `http://` peut être modifiée en chemin, et ses
   requêtes vers l'API emporteraient les jetons de l'utilisateur. Dérogation possible par l'environnement
   (`KARTIER_CORS_EXIGERHTTPS=false`), à n'utiliser que sur décision explicite (réseau privé, recette).
6. **Aucun domaine de production dans le dépôt.** Il n'est pas choisi : c'est une décision du propriétaire. Le profil `prod`
   n'a pas d'origine par défaut et refuse de démarrer sans `KARTIER_CORS_ORIGINES` ; la façon de la fournir est décrite dans
   `docs/configuration.md`.
7. **Documentation de l'API désactivée en production [à valider]** (`springdoc.api-docs.enabled=false`,
   `springdoc.swagger-ui.enabled=false` : 404). Une carte complète de l'API (routes, paramètres, codes d'erreur, rôles) aide
   d'abord un attaquant ; aucun client n'en a besoin à l'exécution (le web et le mobile sont écrits contre le contrat lu en
   développement ou en CI). Alternative écartée : la publier derrière une authentification administrateur, qui demande un
   choix d'accès propre (#24) pour un besoin qui n'existe pas encore. Elle se réactive par l'environnement
   (`SPRINGDOC_APIDOCS_ENABLED=true`) si ce besoin apparaît.
8. **Journaux** : `com.kartier` en DEBUG dans `dev`, au niveau de la racine (INFO) dans le fichier commun, INFO explicite dans
   `prod`, où `org.hibernate.SQL` et `org.hibernate.orm.jdbc.bind` sont aussi fixés à WARN (ni SQL ni valeurs liées, même
   si un réglage plus bavard est ajouté ailleurs ; `spring.jpa.show-sql` reste faux).
9. **Page d'erreur de repli** (`/error` de Spring Boot) en production : `include-message`, `include-stacktrace`,
   `include-binding-errors` à `never`, `include-exception` à faux, écrits explicitement (ce sont les défauts de Spring Boot,
   mais un réglage plus bavard ajouté au fichier commun ne doit pas atteindre la production). Les erreurs de l'API gardent leur
   contrat (ADR 0009).
10. **Tests dans le profil `dev`** (`spring.profiles.active=dev` dans `src/test/resources/application.properties`) : la
    configuration des tests ne change pas par rapport à avant #34. `ProfilProductionParcoursIT` démarre l'application entière
    dans le profil `prod` ; `ProfilsTest` lit les vrais fichiers de chaque profil. La CI n'a rien à définir.

## Conséquences

- Un poste de développement doit définir `SPRING_PROFILES_ACTIVE=dev` (lancement depuis l'IDE, `mvn spring-boot:run`, script
  de lancement local) : sinon, refus de démarrer avec le message qui le dit.
- Un déploiement doit définir `SPRING_PROFILES_ACTIVE=prod`, `KARTIER_CORS_ORIGINES` (https), `DB_URL` et `DB_USERNAME`, en
  plus des secrets déjà obligatoires (`JWT_SECRET`, `DB_PASSWORD`, `KARTIER_KYC_REPERTOIRE`, `KARTIER_KYC_CLE_CHIFFREMENT`).
- Le WebSocket compare désormais ses origines à l'identique (plus de motif) : une valeur à motif de `KARTIER_WS_ORIGINES`
  (`https://*.exemple.ci`) refuse le démarrage au lieu d'être acceptée.
- `.gitignore` ignorait `application-prod.yml` (rubrique « secrets », du temps où ce fichier pouvait en contenir) : il est
  désormais versionné, puisqu'il n'en contient aucun et que la CI en a besoin (`ProfilProductionParcoursIT`).
  `application-local.yml` reste ignoré, pour les réglages personnels d'un poste.

## Dettes et hors de cette décision

- **Repli sur `KARTIER_WS_ORIGINES` sans avertissement** : rien ne signale au démarrage que l'ancien nom est utilisé. À retirer
  quand plus aucun environnement ne le définit (à vérifier par l'exploitant).
- **Fichiers statiques de Swagger UI encore servis en production** (mesuré en e2e) : `/webjars/swagger-ui/5.10.3/index.html`
  répond 200 (ressources statiques de Spring Boot, `/webjars/**` public dans `SecurityConfig`), sans aucun contrat puisque
  `/v3/api-docs` répond 404. Rien de l'API n'est exposé, mais la version de la bibliothèque l'est. Les retirer demande de couper
  les ressources statiques (`spring.web.resources.add-mappings=false`, qui change le traitement des routes inconnues) ou de
  rendre `/webjars/**` non public en production : à traiter à part.
- **#68** (utilisateur en mémoire de Spring Boot) : son mot de passe est journalisé en WARN, donc encore visible en `prod`
  (journaux INFO). Non traité ici.
- **#69** (`spring.jpa.open-in-view`) : le réglage, commun aux profils, ira dans `application.yml`.
- **#70** (préfixe `KARTIER_` de `DB_*` et `JWT_SECRET`) : les valeurs locales de la base sont désormais dans
  `application-dev.yml` ; le repli sur les anciens noms devra être écrit dans les deux fichiers, sur le modèle de
  `${KARTIER_CORS_ORIGINES:${KARTIER_WS_ORIGINES:}}`.
