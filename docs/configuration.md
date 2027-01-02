# Configuration de kartier-backend

Toute valeur secrète vient de l'environnement. Le dépôt n'en contient aucune (#23).

## JDK de compilation (#36)

Le JDK de référence est **21**, celui de la CI, inscrit dans `.java-version` à la racine du module : les outils qui
lisent ce fichier (jenv, asdf, SDKMAN, IDE) s'alignent sans réglage supplémentaire. Le bytecode produit vise de
toute façon 21 (`<java.version>`, donc `maven.compiler.release`), quel que soit le JDK qui lance `javac`.

Un JDK plus récent convient depuis **Lombok 1.18.38** et **ByteBuddy 1.17.5** (#36). Deux blocages distincts se
succédaient sous JDK 25, et il a fallu les lever tous les deux :

1. la **compilation** échouait sur `java.lang.ExceptionInInitializerError: com.sun.tools.javac.code.TypeTag ::
   UNKNOWN` — Lombok atteint des entrailles de `javac` que chaque version majeure déplace ;
2. une fois la compilation passée, les **tests** échouaient sur `Could not modify all classes` : Mockito ne savait
   pas instrumenter le nouveau format de classe, faute d'une ByteBuddy assez récente (Spring Boot 3.2.3 épingle la
   1.14.12, écrasée ici comme l'est déjà `testcontainers.version`).

Retenir la règle plutôt que les numéros : **une montée de JDK exige de vérifier d'abord Lombok *et* ByteBuddy**, et
de relancer la suite sous les deux JDK — la compilation verte ne dit rien des tests.

Le `maven-toolchains-plugin` a été écarté : il imposerait à chaque poste un `~/.m2/toolchains.xml`, donc un réglage
manuel de plus, pour un gain nul une fois le bytecode déjà fixé par `release`.

## Profils (#34)

`SPRING_PROFILES_ACTIVE` choisit le profil : **`prod`** en production, **`dev`** sur un poste de développement. Sans l'un des deux, ou avec les deux, l'application **refuse de démarrer** (`VerificationProfil`), en disant quoi définir. D'autres profils peuvent s'y ajouter (`prod,surveillance`). Décisions et raisons : [`adr/0015-profils-et-origines-navigateur.md`](adr/0015-profils-et-origines-navigateur.md).

| | `dev` (`application-dev.yml`) | `prod` (`application-prod.yml`) |
|---|---|---|
| Journaux de l'application (`com.kartier`) | DEBUG | INFO ; ni SQL ni valeurs liées (`org.hibernate.SQL`, `org.hibernate.orm.jdbc.bind` : WARN) |
| Origines navigateur (CORS de l'API et WebSocket) | `KARTIER_CORS_ORIGINES`, à défaut `http://localhost:4200,http://localhost:3000` ; `http://` accepté | `KARTIER_CORS_ORIGINES` **obligatoire**, `https://` seulement |
| Base de données | `DB_URL`, `DB_USERNAME`, à défaut la base locale | `DB_URL`, `DB_USERNAME` **obligatoires** |
| Documentation de l'API (`/v3/api-docs`, `/swagger-ui.html`) | publiée | **désactivée** (404) |
| Page d'erreur de repli de Spring Boot (`/error`) | réglages par défaut | ni message, ni exception, ni trace, ni erreurs de validation |
| Secrets (`JWT_SECRET`, `DB_PASSWORD`, `KARTIER_KYC_*`) | obligatoires, sans valeur par défaut | obligatoires, sans valeur par défaut |

`application.yml` ne contient que les réglages communs, sans valeur propre au développement. Les tests tournent dans le profil `dev` (`src/test/resources/application.properties`) ; `ProfilProductionParcoursIT` démarre l'application entière dans le profil `prod`. La CI n'a rien à définir.

## Variables

| Variable | Obligatoire | Rôle |
|---|---|---|
| `SPRING_PROFILES_ACTIVE` | **oui** | `prod` en production, `dev` sur un poste de développement. Voir [Profils](#profils-34). |
| `JWT_SECRET` | **oui** | Clé HS256 des jetons, encodée en base64, d'au moins 256 bits. Générer avec `openssl rand -base64 48`. Sans elle, ou si elle est trop courte, mal encodée ou déjà publiée, l'application **refuse de démarrer**. |
| `DB_PASSWORD` | **oui** | Mot de passe PostgreSQL. `SPRING_DATASOURCE_PASSWORD` le remplace s'il est défini. |
| `DB_URL` | en production | Défaut dans le profil `dev` seulement : `jdbc:postgresql://localhost:5432/kartier_db` |
| `DB_USERNAME` | en production | Défaut dans le profil `dev` seulement : `postgres` |
| `KARTIER_CORS_ORIGINES` | **en production** | Origines navigateur autorisées, **une seule liste** pour le CORS de l'API et la poignée de main du WebSocket `/ws`, séparées par des virgules, chacune écrite comme le navigateur l'envoie : `https://admin.exemple.ci`. Vide, mal écrite, avec un joker, ou en `http://` dans le profil `prod` : l'application **refuse de démarrer**, en citant la valeur fautive. Défaut dans le profil `dev` seulement : `http://localhost:4200,http://localhost:3000`. Voir [Origines navigateur](#origines-navigateur-cors-et-websocket-34). |
| `KARTIER_WS_ORIGINES` | non (ancien nom) | Remplacée par `KARTIER_CORS_ORIGINES` (#34). Encore lue quand celle-ci est absente, et s'applique alors **aussi** au CORS de l'API. À renommer là où elle est définie. |
| `KARTIER_ADMIN_EMAIL`, `KARTIER_ADMIN_MOT_DE_PASSE` | non, les deux ensemble | Amorçage de l'administrateur (ci-dessous). Une seule des deux, ou un mot de passe de moins de 12 caractères, refuse le démarrage. |
| `KARTIER_KYC_REPERTOIRE` | **oui** | Chemin **absolu** du répertoire des pièces d'identité (#8), hors de tout dossier servi par un serveur web. Créé au démarrage s'il manque. Absent, relatif, non inscriptible ou désignant un fichier : l'application **refuse de démarrer**. Voir [Pièces d'identité](#pièces-didentité-kyc-8). |
| `KARTIER_KYC_CLE_CHIFFREMENT` | **oui** | Clé maîtresse AES-256 des fichiers privés, encodée en base64 (exactement 32 octets). Générer avec `openssl rand -base64 32`. Elle chiffre les pièces d'identité ; la clé des messages vocaux en est dérivée (#12). Absente ou invalide : l'application **refuse de démarrer**. **La perdre rend toutes les pièces et tous les messages vocaux stockés illisibles.** |
| `KARTIER_AUDIO_REPERTOIRE` | non | Chemin **absolu** du répertoire des messages vocaux (#12). Défaut : le sous-répertoire `messages-vocaux` de `KARTIER_KYC_REPERTOIRE`, donc sur le même volume persistant, sans rien configurer de plus. Relatif : l'application **refuse de démarrer**. Voir [Messages vocaux](#messages-vocaux-12). |
| `KARTIER_SUIVI_PURGE_INTERVALLE`, `KARTIER_SUIVI_PURGE_DELAI_INITIAL` | non | Durées ISO-8601 (défaut `PT5M` chacune) de la purge des positions GPS expirées (#11) : intervalle entre deux purges, et délai avant la première. Voir [Suivi GPS](#suivi-gps-du-prestataire-11). |
| `KARTIER_SEQUESTRE_INTERVALLE`, `KARTIER_SEQUESTRE_DELAI_INITIAL` | non | Durées ISO-8601 (défaut `PT5M` et `PT1M`) des tâches planifiées du séquestre (#5) : intervalle entre deux passages, et délai avant le premier. Voir [Séquestre des fonds](#séquestre-des-fonds-5). |
| `KARTIER_NOTIFICATIONS_ESCALADE_INTERVALLE`, `KARTIER_NOTIFICATIONS_ESCALADE_DELAI_INITIAL`, `KARTIER_NOTIFICATIONS_ESCALADE_LOT` | non | Durées ISO-8601 (défaut `PT1M` et `PT1M`) et taille de lot (défaut `200`) de la cascade des notifications (#39). L'intervalle borne la latence du push ; le lot borne le travail d'un passage. Voir [Cascade des notifications](#cascade-des-notifications-39). |
| `KARTIER_HEATMAP_DUREE_CACHE` | non | Durée ISO-8601 pendant laquelle un calcul de la heatmap des demandes est servi par le cache en mémoire (#15). Défaut `PT1H` ; de `PT1S` à `PT24H`, sinon l'application **refuse de démarrer**. Voir [Heatmap des demandes](#heatmap-des-demandes-15). |
| `KARTIER_COHORTES_DUREE_CACHE` | non | Durée ISO-8601 pendant laquelle un calcul de la rétention des cohortes est servi par le cache en mémoire (#17). Défaut `PT1H` ; de `PT1S` à `PT24H`, sinon l'application **refuse de démarrer**. Voir [Rétention des cohortes](#rétention-des-cohortes-17). |

Exemple en local (PowerShell) :

```powershell
$env:SPRING_PROFILES_ACTIVE = "dev"
$env:JWT_SECRET = "<sortie de openssl rand -base64 48>"
$env:DB_PASSWORD = "<mot de passe de votre base locale>"
$env:KARTIER_KYC_REPERTOIRE = "C:\kartier-donnees\kyc"
$env:KARTIER_KYC_CLE_CHIFFREMENT = "<sortie de openssl rand -base64 32>"
mvn spring-boot:run
```

Les tests n'ont besoin d'aucune de ces deux variables KYC : `ConfigurationKycDeTest` (code de test, absent du jar) fournit un répertoire temporaire et une clé tirée au hasard. Les messages vocaux des tests vont dans son sous-répertoire `messages-vocaux`.

En production (jar ou conteneur) : `SPRING_PROFILES_ACTIVE=prod`, `KARTIER_CORS_ORIGINES`, `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, `JWT_SECRET`, `KARTIER_KYC_REPERTOIRE`, `KARTIER_KYC_CLE_CHIFFREMENT`, puis `java -jar kartier-backend.jar`.

## Origines navigateur (CORS et WebSocket, #34)

Un navigateur n'autorise une page à appeler l'API, ou à ouvrir le WebSocket `/ws`, que si l'origine de cette page (`https://admin.exemple.ci`) figure dans `KARTIER_CORS_ORIGINES`. L'application mobile n'envoie pas d'en-tête `Origin` : elle n'est pas concernée.

| Sujet | Règle |
|---|---|
| Domaine de production | **Pas encore choisi** : aucun domaine n'est écrit dans le dépôt. Au déploiement, définir `KARTIER_CORS_ORIGINES` avec l'origine exacte du client web (plusieurs : séparées par des virgules, par exemple l'administration et le site public). Sans elle, le profil `prod` refuse de démarrer. |
| Écriture | Exactement comme le navigateur l'envoie : `https://` + hôte en minuscules + `:port` seulement s'il n'est pas celui du schéma. Ni chemin, ni barre oblique finale, ni joker. Le message de refus donne la forme à écrire (`« https://admin.exemple.ci/ » : écrire « https://admin.exemple.ci »…`). |
| Comparaison | À l'identique, pour l'API comme pour le WebSocket (brut et SockJS). Une autre origine reçoit **403**, sans en-tête CORS. |
| API (`/api/**`) | Méthodes `GET`, `POST`, `PUT`, `DELETE`, `OPTIONS` ; tout en-tête de requête ; identifiants autorisés ; en-têtes exposés au client web : `X-Correlation-Id` (#28) et `X-Curseur-Suivant` (#32). |
| `http://` en production | Refusé (`kartier.cors.exiger-https`, vrai sauf dans le profil `dev`). Une dérogation (`KARTIER_CORS_EXIGERHTTPS=false`) n'est envisageable que derrière un réseau privé : elle relève d'une décision explicite, à consigner. |

Au refus de démarrer, le journal cite chaque origine fautive et la règle enfreinte (relevé sur le jar, profil `prod`, `KARTIER_CORS_ORIGINES=https://app.exemple.ci,http://admin.exemple.ci`) ; la ligne `Origin` désigne l'endroit d'`application.yml` qui lit `KARTIER_CORS_ORIGINES` (à défaut `KARTIER_WS_ORIGINES`) :

```
APPLICATION FAILED TO START
…
    Property: kartier.cors.originesAutorisees
    Value: "[https://app.exemple.ci, http://admin.exemple.ci]"
    Origin: class path resource [application.yml] from <jar> - 57:26
    Reason: « http://admin.exemple.ci » : https obligatoire dans ce profil (kartier.cors.exiger-https)
```

Sans `SPRING_PROFILES_ACTIVE` : `java.lang.IllegalStateException: Aucun profil choisi (profils actifs : aucun) : définir SPRING_PROFILES_ACTIVE=prod en production, ou SPRING_PROFILES_ACTIVE=dev sur un poste de développement (docs/configuration.md)`.

Pour vérifier après déploiement (pré-vol CORS ; `200` et `Access-Control-Allow-Origin` attendus pour l'origine du client web, `403` pour toute autre) :

```sh
curl -si -X OPTIONS https://<api>/api/v1/demandes/mes-demandes -H "Origin: https://<client web>" -H "Access-Control-Request-Method: GET"
```

## Pièces d'identité (KYC, #8)

Les prestataires envoient leur CNI par `POST /api/v1/prestataires/kyc/submit` (multipart, partie `document` : JPEG, PNG ou PDF, 5 Mo au plus). Le format est déterminé par les octets du fichier, jamais par son nom ni par le `Content-Type` annoncé.

| Sujet | Règle |
|---|---|
| Emplacement | `KARTIER_KYC_REPERTOIRE`. L'application ne sert aucun fichier du disque ; un serveur frontal (nginx, Dokploy…) ne doit pas non plus exposer ce répertoire. En conteneur, le monter comme volume persistant, sinon les pièces disparaissent au redéploiement. |
| Noms | Un fichier par pièce, nommé par un UUID aléatoire, sans extension. Le nom d'origine n'est jamais utilisé. La base ne garde que cette clé (`kyc_dossiers.cle_document`), jamais une URL. |
| Chiffrement | AES-256-GCM, IV aléatoire par fichier, clé de stockage liée au chiffré : un fichier altéré, ou recopié sous le nom d'un autre, est refusé à la lecture. |
| Droits | Sur Linux : répertoire `rwx------` s'il est créé par l'application, fichiers `rw-------`. Un répertoire existant plus ouvert déclenche un avertissement au démarrage. |
| Lecture | Uniquement `GET /api/v1/admin/users/{id}/kyc-document` (rôle ADMIN), en pièce jointe, jamais mis en cache. Chaque lecture et chaque décision écrivent une ligne sur le journal `com.kartier.audit.kyc` (identifiants seulement). |
| Resoumission | Après un refus, la nouvelle pièce remplace l'ancienne, dont le fichier est effacé après validation de la transaction. |
| Sauvegarde | Sauvegarder le répertoire **et** la clé, **séparément** : la clé dans le gestionnaire de secrets, jamais à côté des fichiers. |

Limites connues : pas de rotation de clé (l'octet de version du format la prévoit) ; un arrêt brutal entre l'écriture du fichier et la validation de la transaction peut laisser un fichier orphelin (chiffré, référencé par aucun dossier) ; aucune durée de conservation n'est encore appliquée aux pièces refusées ou validées.

## Messages vocaux (#12)

Un participant d'une conversation envoie un message vocal par `POST /api/v1/messages/audio` (multipart : champ `conversationId`, partie `audio`) ; les participants l'écoutent par `GET /api/v1/messages/audio/{id du message}`. Le format et la durée sont déterminés par le serveur, jamais par le nom du fichier, le `Content-Type` annoncé ni une durée déclarée par le client.

| Sujet | Règle |
|---|---|
| Formats | M4A (conteneur MPEG-4, pistes audio AAC uniquement, non fragmenté), Ogg (codec Opus uniquement), MP3 (MPEG-1/2/2.5 Layer III). Reconnus aux octets, puis analysés en entier. |
| Taille | 2 Mio au plus par fichier. Une requête d'envoi annoncée au-delà de 2 Mio + 64 Kio est refusée (413) avant toute lecture du corps ; la limite multipart globale (6 Mo, pour les pièces d'identité) borne les envois de taille inconnue. |
| Durée | Mesurée par le serveur dans le fichier : trames MP3, paquets Opus (moins le pré-saut), tables de temps et en-têtes MPEG-4 (la plus longue). 60 s annoncées aux clients ; refus au-delà de 60,5 s mesurées (remplissage des encodeurs et arrêt du minuteur : un enregistrement de 60 s mesure 60,01 à 60,27 s selon l'encodeur). |
| Emplacement | `KARTIER_AUDIO_REPERTOIRE`, ou à défaut `KARTIER_KYC_REPERTOIRE/messages-vocaux`. Même règles que les pièces d'identité : jamais servi par un serveur frontal, volume persistant en conteneur, `rwx------` / `rw-------` sur Linux. |
| Noms | Un fichier par message, nommé par un UUID aléatoire, sans extension. La base ne garde que cette clé (`messages.cle_audio`), le format et la durée, jamais une URL. L'API désigne un message vocal par l'identifiant du message, jamais par la clé. |
| Chiffrement | AES-256-GCM, comme les pièces d'identité, avec une clé **dérivée** de `KARTIER_KYC_CLE_CHIFFREMENT` par HKDF-SHA256 (contexte `kartier/messages-vocaux/aes-256-gcm/v1`) : un fichier d'un coffre ne se déchiffre pas dans l'autre. |
| Écoute | Participants de la conversation seulement (403 identique pour un message inexistant ou d'autrui). Flux avec le type réel, `X-Content-Type-Options: nosniff`, `Cache-Control: no-store`, `Content-Security-Policy: default-src 'none'; sandbox`. Requêtes `Range` acceptées (206 ; 416 hors du fichier). |
| Transactions | Le fichier est écrit dans la transaction de l'envoi : si l'enregistrement du message échoue, il est effacé. |
| Sauvegarde | Sauvegarder le répertoire des messages vocaux avec celui des pièces, et la clé maîtresse à part (gestionnaire de secrets). |

Limites connues : un fichier est déchiffré en entier en mémoire à chaque lecture (2 Mio au plus) avant d'être servi ; aucune suppression de message vocal n'existe encore, et la suppression d'un compte en base (cascade sur `messages`) laisse ses fichiers sur le disque ; un arrêt brutal entre l'écriture du fichier et la validation peut laisser un fichier orphelin ; aucune durée de conservation n'est appliquée.

## Suivi GPS du prestataire (#11)

Le prestataire d'une demande `EN_COURS` publie sa position (`POST /api/v1/tracking/{demandeId}/position`) ; le client de la demande la reçoit en temps réel sur le topic STOMP `/topic/tracking.{demandeId}`, ou la lit (`GET` sur la même route). Une position GPS est une donnée personnelle sensible :

| Sujet | Règle |
|---|---|
| Ce qui est stocké | Table `positions_suivi` (V18) : **une ligne par demande**, la dernière position reçue (latitude, longitude, instant de réception par le serveur). Ni trajet, ni identité du prestataire, ni précision ou horodatage du téléphone. |
| Durée | **4 h** après réception (`PositionSuivi.DUREE_CONSERVATION`). Une position expirée n'est plus jamais renvoyée ; la purge planifiée l'efface ensuite de la base (au plus `KARTIER_SUIVI_PURGE_INTERVALLE` plus tard). |
| Fin d'intervention | Dès que la demande quitte `EN_COURS` (terminée), sa position est **effacée dans la même transaction**. Elle disparaît aussi avec la demande (`ON DELETE CASCADE`). |
| Qui voit | Seul le **client** de la demande (abonnement STOMP et lecture). Ni un tiers, ni le prestataire lui-même : un jeton de prestataire volé ne permet pas de le pister. |
| Journaux | Aucune coordonnée n'est journalisée par l'application. |
| Plusieurs instances | La purge est idempotente : chaque instance peut la lancer. En revanche le broker STOMP est en mémoire (`enableSimpleBroker`, #22) : un client ne reçoit que les positions publiées sur l'instance où il est connecté. Un déploiement à plusieurs instances exigera un relais de broker (RabbitMQ…), comme pour le chat. |

Pour contrôler après déploiement que rien ne s'accumule :

```sql
SELECT count(*) AS positions, min(recue_le) AS plus_ancienne FROM positions_suivi;
```

`plus_ancienne` ne doit jamais dépasser 4 h et quelques minutes. Comme pour V14, la base et l'application doivent partager le même fuseau horaire (`TIMESTAMP` sans fuseau).

## Heatmap des demandes (#15)

`GET /api/v1/admin/analytics/heatmap?periode=7j|30j|90j` (administrateurs actifs) : par quartier, demandes de la période, catégorie dominante et taux de satisfaction. Définitions et décisions : [`adr/0004-heatmap-demandes.md`](adr/0004-heatmap-demandes.md).

| Sujet | Règle |
|---|---|
| Cache | En mémoire, une entrée par période, servie `KARTIER_HEATMAP_DUREE_CACHE` (une heure par défaut) ; la réponse donne `calculeLe` et `valableJusqua`. Chaque instance a son propre cache. |
| Journal | Chaque calcul écrit une ligne `Heatmap <période> calculée en <n> ms` (logger `com.kartier.infrastructure.cache.CacheHeatmapMemoire`) : une lecture servie par le cache n'en écrit pas. |
| Coût | Un calcul : deux requêtes (l'administrateur, l'agrégation) ; une lecture servie : une (l'administrateur). |
| Données | Agrégats seulement : aucun identifiant d'utilisateur, aucune coordonnée de demande. |

## Rétention des cohortes (#17)

`GET /api/v1/admin/analytics/cohorts?depuis=AAAA-MM&jusqua=AAAA-MM` (administrateurs actifs, paramètres facultatifs : par défaut les 12 derniers mois) : par mois d'inscription, clients, prestataires et ensemble, part des inscrits actifs à J+30, J+60 et J+90. Définitions et décisions : [`adr/0006-cohortes-retention.md`](adr/0006-cohortes-retention.md).

| Sujet | Règle |
|---|---|
| Actif | Au moins une interaction dans les 30 jours qui précèdent le jalon : [J+N−30, J+N[ après l'inscription. Les interactions sont les lignes de la vue `activites_utilisateurs` (V24) ; les connexions ne sont pas enregistrées. |
| Observable | Un jalon n'est mesuré qu'à partir du 1er du mois suivant + N jours (`observableLe`) ; avant, `EN_COURS`, sans taux. |
| Plage | 24 mois au plus, jamais après le mois en cours, pas avant `2000-01` ; sinon 400. |
| Cache | En mémoire, une entrée par plage (16 au plus, la moins récemment lue part la première), servie `KARTIER_COHORTES_DUREE_CACHE` (une heure par défaut) ; la réponse donne `calculeLe` et `valableJusqua`. Un seul calcul à la fois par instance. Chaque instance a son propre cache. |
| Journal | Chaque calcul écrit une ligne `Rétention des cohortes <depuis> à <jusqua> calculée en <n> ms` (logger `com.kartier.infrastructure.cache.CacheRetentionCohortesMemoire`). |
| Coût | Un calcul : deux requêtes (l'administrateur, le relevé) ; une lecture servie : une (l'administrateur). |
| Données | Comptes seulement : aucun identifiant d'utilisateur. |

## Cascade des notifications (#39)

Une notification est déposée dans la boîte de réception, puis poussée sur l'appareil ; si elle reste **non lue**, un
SMS suit 30 minutes plus tard, puis un WhatsApp 30 minutes après. Ouvrir sa boîte arrête la cascade. Décisions et
compromis : [`adr/0018-cascade-des-notifications.md`](adr/0018-cascade-des-notifications.md).

| Sujet | Règle |
|---|---|
| Fournisseurs | **Aucun n'est intégré** : ni push, ni SMS, ni WhatsApp (#10). L'application démarre sans configuration de notification externe ; chaque tentative est tracée `INDISPONIBLE` et la cascade monte quand même au barreau suivant. |
| Barreaux | `IN_APP` immédiat (dans la transaction du use case), `PUSH` au premier passage qui suit, `SMS` à +30 min, `WHATSAPP` à +60 min. Un seul barreau par passage. |
| Fenêtre | Au-delà de **24 h** après sa création, une notification n'est plus escaladée : elle reste dans la boîte. Protège la mise en service et les redémarrages après un arrêt prolongé. |
| Préférences | `GET` et `PUT /api/v1/notifications/preferences`. Ce sont les **refus** qui sont conservés : sans réglage, tout est accepté, et un canal ajouté plus tard l'est aussi. La boîte de réception ne se refuse pas. |
| Idempotence | La tentative est **réservée avant d'être envoyée**, sur la clé `(notification, canal)` : plusieurs instances peuvent tourner, celle qui perd la réservation n'envoie rien. |
| Tâche planifiée | Toutes les `KARTIER_NOTIFICATIONS_ESCALADE_INTERVALLE` (1 min), par lots de `KARTIER_NOTIFICATIONS_ESCALADE_LOT` (200). Journal `com.kartier.bootstrap.planification.PlanificationNotifications`. |

Pour contrôler après déploiement :

```sql
SELECT canal, issue, count(*) FROM notification_envois GROUP BY canal, issue ORDER BY canal, issue;
```

Tant qu'aucun fournisseur n'est intégré, seule l'issue `INDISPONIBLE` doit apparaître : la table montre alors
exactement ce qui *aurait* été envoyé, à qui et quand. Une ligne dont l'`issue` est **vide** signale un processus
interrompu entre la réservation et l'envoi (ADR 0018, dette déclarée) ; elle ne se reprend pas toute seule.

```sql
SELECT count(*) FROM notification_envois WHERE issue IS NULL;
```

## Séquestre des fonds (#5)

Kartier détient le paiement d'une demande jusqu'à la fin de la prestation, puis le libère au prestataire, le rembourse au client ou le répartit selon la décision d'un litige. Décisions et raisons : [`adr/0005-sequestre-des-fonds.md`](adr/0005-sequestre-des-fonds.md).

| Sujet | Règle |
|---|---|
| Prestataire de paiement | **Aucun n'est intégré** (#4, en attente des clés sandbox). L'application démarre sans configuration de paiement ; aucun séquestre ne peut détenir de fonds (`HELD`), et aucun ordre de règlement n'est jamais noté transmis. |
| Ouverture | À l'acceptation d'un devis : séquestre `PENDING` (« en attente de paiement »), au montant du devis. |
| Libération | Par le client (`PUT /api/v1/demandes/{id}/sequestre/liberer`) une fois la demande terminée, ou automatiquement 7 jours après la clôture (fin du délai de signalement des litiges), au plus un intervalle plus tard. |
| Litiges | Un litige en cours (signalement, médiation, arbitrage) gèle tout mouvement ; un litige tranché impose sa répartition. |
| Tâches planifiées | Régularisation et transmission des règlements, toutes les `KARTIER_SEQUESTRE_INTERVALLE` (5 min). Idempotentes : plusieurs instances peuvent tourner. Journal `com.kartier.bootstrap.planification.PlanificationSequestres`. |

Pour contrôler après déploiement :

```sql
SELECT statut, reglement, count(*), sum(montant_xof) FROM transactions GROUP BY statut, reglement ORDER BY statut;
```

Tant que #4 n'est pas livré, seuls `PENDING` et `CANCELLED` doivent apparaître. Un ordre `A_TRANSMETTRE` qui dure signifie que le prestataire de paiement est absent ou indisponible : le journal le dit à chaque passage (`ordre(s) de règlement en attente, non transmis`).

## Administrateur

Le mot de passe de l'administrateur ne vit plus dans une migration. Au démarrage, si `KARTIER_ADMIN_EMAIL` et `KARTIER_ADMIN_MOT_DE_PASSE` sont définis :

| Situation | Effet |
|---|---|
| aucun compte avec cet email | un administrateur actif est **créé** |
| administrateur **verrouillé** (désactivé par V12) | il est **réactivé** avec ce mot de passe |
| administrateur actif | **rien** : un mot de passe en service n'est jamais écrasé au démarrage |
| compte existant non administrateur | **refus de démarrer** : aucun compte n'est promu |

Une fois l'administrateur créé ou réactivé, retirer `KARTIER_ADMIN_MOT_DE_PASSE` de l'environnement.

### V12 : verrouillage de l'administrateur au mot de passe public
La migration V7 créait `admin@kartier.com` avec un mot de passe publié dans le dépôt. V12 verrouille tout administrateur qui l'utilise encore : compte désactivé, mot de passe rendu inutilisable. Pour le réactiver, démarrer une fois avec `KARTIER_ADMIN_EMAIL=admin@kartier.com` et un nouveau `KARTIER_ADMIN_MOT_DE_PASSE`.

## Rotation après #23 (à faire par l'exploitant)
Les valeurs suivantes ont été publiées dans l'historique du dépôt (commit `13c8d10`). Elles doivent être considérées comme connues :

- [ ] **Secret JWT** : en générer un nouveau sur **chaque** environnement. Tous les jetons émis avec l'ancien deviennent invalides, et les utilisateurs se reconnectent.
- [ ] **Mot de passe PostgreSQL** (`postgres` / `seven`) : le changer sur toute base où il a servi, **y compris les autres projets** qui partageraient la même instance, puis le fournir via `DB_PASSWORD`.
- [ ] **Administrateur** : vérifier après déploiement que V12 a été appliquée (`SELECT version FROM flyway_schema_history WHERE version = '12'`), puis réactiver l'administrateur comme décrit plus haut.
- [ ] **Comptes ADMIN créés par la faille #20** : voir la requête d'audit dans #20, à exécuter **après** la rotation du secret JWT.

Le choix de ne pas réécrire l'historique git est expliqué dans [`adr/0001-secrets-historique-git.md`](adr/0001-secrets-historique-git.md).

## V14 : évaluations antérieures au double aveugle (#7, #25)
Avant #25, une évaluation pouvait être écrite sans demande, sur une demande non terminée ou par un tiers. V14 ne détruit rien : ces évaluations sont **déplacées** dans `evaluations_archivees`, avec un motif, et ne comptent plus ni dans le profil ni dans le Trust Score. Le journal de démarrage (Flyway) affiche le bilan par motif. Pour le relire après déploiement :

```sql
SELECT motif, count(*) FROM evaluations_archivees GROUP BY motif ORDER BY motif;
```

Les évaluations conservées reçoivent une date de révélation (`revealed_at`) calculée avec la règle de l'application : seconde note de la demande, ou au plus tard clôture + 72 h. La base et l'application doivent partager le même fuseau horaire (dates en `TIMESTAMP` sans fuseau, comme le reste du schéma).

## Après #24 : services et demandes créés hors de leur rôle
Depuis #24, seul un prestataire actif publie un service, et seul un client actif crée une demande, adressée à un prestataire actif ou à personne (règle et endpoints : [`adr/0007-controle-acces-par-role.md`](adr/0007-controle-acces-par-role.md)). Avant, n'importe quel compte pouvait le faire et désigner n'importe quel compte comme prestataire. Aucune migration ne réécrit ces données : à contrôler après déploiement.

```sql
-- Services publiés par un compte qui n'est pas prestataire (déjà absents de la recherche).
SELECT s.id, s.prestataire_id, u.role, s.disponible, s.created_at
FROM services_offerts s JOIN users u ON u.id = s.prestataire_id
WHERE u.role <> 'PRESTATAIRE'
ORDER BY s.created_at;

-- Demandes créées par un compte qui n'est pas client, ou adressées à un compte qui n'est pas prestataire.
SELECT d.id, d.statut, d.created_at, c.role AS role_client, p.role AS role_prestataire,
       d.prestataire_id = d.client_id AS adressee_a_soi_meme
FROM demandes d
JOIN users c ON c.id = d.client_id
LEFT JOIN users p ON p.id = d.prestataire_id
WHERE c.role <> 'CLIENT' OR (d.prestataire_id IS NOT NULL AND p.role <> 'PRESTATAIRE')
ORDER BY d.created_at;
```

Un service trouvé peut être retiré (`UPDATE services_offerts SET disponible = FALSE WHERE id = …`). Une demande trouvée se traite au cas par cas : son prestataire désigné agit encore comme tel **sur cette demande** (devis, statut, suivi), et elle peut porter un devis accepté, un séquestre ou un litige ; une demande `OUVERTE` sans devis accepté peut simplement être annulée.

## Erreurs et identifiant de corrélation (#28)
Toute réponse de l'API porte l'en-tête `X-Correlation-Id` (un UUID tiré par le serveur ; celui qu'enverrait le client est ignoré), et tout corps d'erreur le répète dans son champ `correlationId`, avec un `code` stable (contrat : [`adr/0009-contrat-des-erreurs.md`](adr/0009-contrat-des-erreurs.md) et l'OpenAPI). Une erreur interne (5xx) est journalisée en **ERROR**, avec la trace complète :

```
… ERROR … [3f2a1c4e-…] … GlobalExceptionHandler : Erreur interne 500 (correlationId=3f2a1c4e-…) sur POST /api/v1/…
```

Pour retrouver la trace d'une erreur signalée par un utilisateur, chercher l'identifiant qu'il transmet dans le journal : `logging.pattern.correlation` (`application.yml`) l'écrit sur **chaque** ligne de la requête, y compris celles de Hibernate (erreur SQL d'origine). Un refus (4xx) n'est journalisé qu'en DEBUG, sans son message. Une configuration de journalisation remplacée (`logback-spring.xml`, agrégateur de journaux) doit garder la valeur MDC `correlationId`.

## Révocation des sessions des comptes désactivés (#29, V25)
L'état du compte est relu en base à **chaque** requête authentifiée et à chaque trame STOMP qui agit (contrat et choix : [`adr/0010-revocation-sessions-comptes-desactives.md`](adr/0010-revocation-sessions-comptes-desactives.md)). Un compte désactivé (`PUT /admin/users/{id}/toggle-actif`) est refusé dès la requête suivante (403 `COMPTE_DESACTIVE`) et ses sessions temps réel sont fermées ; réactivé, il doit se reconnecter : ses anciens jetons restent refusés (401 `SESSION_REVOQUEE`).

- **Au déploiement de V25**, les jetons déjà émis ne portent pas de version : ils sont refusés, et **chaque utilisateur se reconnecte une fois**.
- **Intervention en SQL** : `UPDATE users SET actif = FALSE WHERE id = …` suffit à bloquer un compte dès la requête suivante, mais ne révoque pas ses jetons. Pour les révoquer aussi (et fermer la porte à une réactivation qui les ferait revivre), avancer la version dans la même requête :

```sql
UPDATE users SET actif = FALSE, version_jetons = version_jetons + 1 WHERE id = '…';
```

Les sessions STOMP déjà ouvertes ne sont fermées que par la désactivation via l'API. Après une intervention en SQL, elles ne peuvent plus s'abonner à rien, mais leurs abonnements déjà acceptés reçoivent encore les diffusions jusqu'à leur déconnexion ou au redémarrage de l'application : préférer l'API.
