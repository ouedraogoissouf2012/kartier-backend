# ADR 0013 : pagination bornée des listes, par curseur (clé de tri), corps inchangé

- **Statut** : proposé, 2026-12-26 (#32), à valider par le propriétaire du dépôt (décisions marquées **[à valider]**)
- **Contexte** : aucune liste de l'API n'était bornée. Lu sur le code de la tête de #99 (`6ff2feb`) :
  - `GET /chat/conversations/{id}/messages` prenait `page` (0 par défaut) et `size` (50 par défaut) **sans borne** : un
    client pouvait demander `size=1000000` ; une page négative sortait en 500 (`PageRequest.of` lève
    `IllegalArgumentException`, ADR 0009) ; le tri était **croissant**, si bien que la page 0 — la seule que le mobile
    demande (`page=0&size=50`) — contenait les 50 messages les plus **anciens** : au-delà de 50 messages, une conversation
    n'affichait plus jamais ses derniers messages, et la confirmation des envois du mode hors ligne (PR mobile #57, qui
    cherche le message envoyé dans cette page) ne pouvait plus aboutir ;
  - toutes les autres listes rendaient **tout**, sans paramètre ; `GET /admin/users` n'avait même pas d'ordre
    (`findAll()` sans `ORDER BY`) ; les listes triées par date ne départageaient pas deux dates égales (ordre non
    déterministe d'une lecture à l'autre).

## Recensement des endpoints de liste

| Endpoint (rôle) | Avant #32 : paramètres, taille, ordre | Après #32 |
|---|---|---|
| `GET /demandes/mes-demandes` (CLIENT) | aucun ; toutes ; `created_at` décroissant | **paginée** : 50 par défaut, 100 au plus ; `created_at`, puis `id`, décroissants |
| `GET /demandes/recues` (PRESTATAIRE) | aucun ; toutes ; `created_at` décroissant | **paginée**, même ordre |
| `GET /chat/conversations` | aucun ; toutes ; `created_at` décroissant | **paginée** ; `created_at`, `id` décroissants |
| `GET /chat/conversations/{id}/messages` | `page`, `size` sans borne ; `created_at` **croissant** (page 0 = les plus anciens) | **paginée** en remontant le temps : 1re page = les plus récents, chaque page rendue dans l'ordre chronologique ; `page` (0 seulement) et `size` (synonyme de `taille`) encore acceptés |
| `GET /notifications` | aucun ; toutes ; `created_at` décroissant | **paginée** ; `created_at`, `id` décroissants |
| `GET /admin/users` (ADMIN) | aucun ; tous ; **aucun ordre** | **paginée** ; inscription (`created_at`), `id` décroissants |
| `GET /admin/kyc?statut=` (ADMIN) | `statut` ; toute la file ; `soumis_le`, `prestataire_id` croissants | **paginée**, même ordre |
| `GET /admin/disputes?statut=` (ADMIN) | `statut` répétable ; toute la file ; `ouvert_le`, `id` croissants | **paginée**, même ordre |
| `GET /demandes/{id}/devis` (participants) | aucun ; tous ; `propose_le`, `id` décroissants ; un prestataire peut remplacer son devis sans limite | **paginée**, même ordre |
| `GET /demandes/{id}/disputes` | aucun ; tous ; `ouvert_le`, `id` décroissants | **inchangée** : au plus 2 par construction (un litige par participant et par demande, `Litige.exigerDemandeLibre`, `Litige.java:293`) |
| `GET /services/search` | `lat`, `lon`, `rayon`, `categorie` ; 50 au plus (`LIMIT`) ; score | **inchangée** : bornée par construction ; le score est calculé sur les 50 plus proches (#13) |
| `GET /users/{id}/profile`, `GET /users/me` | services et évaluations révélées **embarqués**, sans borne | **inchangée, hors périmètre** : voir « Hors de cette décision » |
| `GET /admin/analytics/heatmap`, `/cohorts`, `GET /admin/stats`, `GET /notifications/count` | bornés par construction (un quartier, 24 mois au plus) ou valeurs uniques | inchangés |

## Décisions

1. **Pagination par curseur (« keyset ») pour toutes les listes, pas par numéro de page [à valider].** Chaque liste a un
   ordre **total** : sa date, puis son identifiant (qui départage les dates égales, dans l'ordre de PostgreSQL). Le
   curseur est la clé de tri du dernier élément rendu ; la page suivante reprend **strictement après** :
   `WHERE … AND (date < :date OR (date = :date AND id < :id)) ORDER BY date DESC, id DESC` (sens inverse pour les files
   d'examen, du plus ancien au plus récent). Raisons :
   - un élément ajouté entre deux pages (un message, une notification, une demande) ne décale rien : un `OFFSET`
     rendrait deux fois le dernier élément de la page précédente ; un dossier décidé pendant qu'un administrateur lit la
     file ne fait pas sauter le suivant (mesuré : `PaginationParcoursIT.stableAuxInsertions`) ;
   - la page coûte la même chose quelle que soit sa position (lecture d'index bornée), là où `OFFSET n` lit et jette
     `n` lignes ;
   - un fil de discussion se lit en remontant le temps et une synchronisation incrémentale (#101) reprend « après la
     dernière position connue » : deux usages de curseur, pas de numéro de page.
   Une seule mécanique, les mêmes paramètres et le même en-tête pour les neuf listes, y compris celles de
   l'administration : le tableau de l'annuaire n'affichera plus « page 3 sur 12 » sans un total (décision 6).
2. **Contrat HTTP, rétrocompatible** (`PaginationHttp`, `DocumentationPagination`) :
   - paramètres facultatifs `taille` (1 à 100, **50 par défaut**) et `curseur` (jeton opaque) ;
   - **corps inchangé** : le tableau JSON des éléments de la page. Un client d'avant #32, qui n'envoie rien et lit un
     tableau, continue de fonctionner : il reçoit la première page ;
   - en-tête **`X-Curseur-Suivant`** quand une page suit, **absent sur la dernière** ; le client le renvoie tel quel dans
     `curseur`. Exposé aux navigateurs par CORS (`Access-Control-Expose-Headers`, avec `X-Correlation-Id`) et publié dans
     l'OpenAPI sur la réponse 200 de chaque liste paginée (tiré du paramètre `curseur`, sans annotation à recopier).
   **[à valider]** Une enveloppe `{elements, curseurSuivant}` aurait été plus visible dans le contrat, mais elle cassait
   les deux clients (le web comme le mobile lisent un tableau), sans migration possible sans double contrat. Un en-tête
   `Link` (RFC 8288) a été écarté : URL absolue à reconstruire derrière un mandataire, et plus pénible à lire côté
   clients qu'un jeton seul ; il pourra s'ajouter plus tard sans rien casser.
3. **Taille : 50 par défaut, 100 au plus, refus au-delà [à valider].** 50 est la page que le mobile demandait déjà aux
   messages ; 100 borne la réponse (mémoire du serveur, données mobiles) tout en laissant l'administration lire vite une
   file. Une taille hors de [1, 100] est **refusée** (400), jamais ramenée en silence à la borne : un client qui demande
   500 croirait avoir tout reçu.
4. **Le curseur est un jeton opaque, ni chiffré ni signé** : base64url de `1|<date ISO-8601 locale>|<uuid>`
   (`Curseur`). Il ne donne accès à rien : chaque requête filtre toujours par l'appelant (son identifiant, sa
   participation, son rôle) ; le forger revient à choisir où commence sa propre lecture (vérifié :
   `PaginationParcoursIT.curseurSansPrivilege`). La lecture refuse tout ce que le serveur n'aurait pas pu écrire, y
   compris une date hors des années 1 à 9999 : PostgreSQL ne compare pas `+294277-01-01` et répondrait par une erreur
   interne. Le `1|` permet de changer de format sans casser les jetons en circulation.
5. **Historique des messages : en remontant le temps, chaque page dans l'ordre chronologique.** Le port lit du plus
   récent au plus ancien (même règle que les autres listes) ; le use case rend la page à l'endroit (`Tranche.inversee`),
   parce que le mobile affiche la liste telle quelle et ajoute à la fin les messages reçus en temps réel. Les anciens
   paramètres restent acceptés pour le mobile : `size` est un synonyme de `taille` (les deux ensemble et différents :
   400) ; `page` n'est plus accepté qu'à 0 (400 au-delà, négatif compris) : un numéro de page désignait un décalage, que
   le curseur remplace, et le servir en silence rendrait d'autres messages qu'avant.
6. **Pas de total ni de comptage [à valider].** La page lit `taille + 1` lignes : la ligne de plus, jamais rendue, dit
   seule qu'une page suit (`Tranches`). Une page = **une** instruction SQL, la première comme les suivantes, ce que
   vérifient les IT d'adapter (nombre exact) et `RequetesParListeParcoursIT` / `PaginationParcoursIT` (constance) : la
   règle de #31 (ADR 0012) tient. Un total (`X-Total-Count`) demanderait un `COUNT` par page ; il ne sert qu'à
   l'administration, qui aura besoin de filtres côté serveur (voir « Conséquences ») : il se décidera avec eux.
7. **Refus typés (ADR 0009)** : `PaginationInvalideException` (famille `SaisieInvalideException`), code
   **`PAGINATION_INVALIDE`** (400) pour une taille hors bornes, un curseur illisible ou forgé, une page autre que 0, ou
   `size` contredisant `taille` ; le message nomme le paramètre et les valeurs acceptées, jamais la valeur reçue. Une
   taille qui n'est pas un entier reste un `PARAMETRE_INVALIDE` (400) de Spring.
8. **Une page coûte la même chose à toute profondeur : borne redondante et index (mesurés).** Plans `EXPLAIN (ANALYZE,
   BUFFERS)` des requêtes de Hibernate (paramètres liés, plan personnalisé puis générique), PostgreSQL 15, schéma des
   migrations, une conversation de 100 000 messages, un destinataire de 50 000 notifications, 50 000 comptes, une file de
   20 000 dossiers (`tmp-back/issue-32/index`, journal joint à la PR) :

   | Lecture (page de 50 au milieu de la liste) | Condition de position seule | + borne `date <= :date` |
   |---|---|---|
   | messages, index composite | 49 999 lignes écartées, 19 ms | 51 lignes, 0,16 ms |
   | notifications, index composite | 24 999 lignes écartées, 7,9 ms | 51 lignes, 0,08 ms |
   | comptes, index composite | 25 003 lignes écartées, 8,6 ms | 51 lignes, 0,09 ms |
   | file KYC, index existant `(statut, soumis_le)` | 9 999 lignes écartées, 2,9 ms | 53 lignes, 0,10 ms |

   - **La borne redondante** (`date <= :date`, ou `>=` pour les files) ne change pas le résultat mais devient la
     condition de début de lecture de l'index ; sans elle, la position n'est qu'un filtre et une page profonde coûte
     autant qu'un `OFFSET`. Elle est dans les neuf requêtes de page suivante ; `RequetesDePageTest` en fait une règle
     (aucun test de résultat ne verrait sa disparition) et `MigrationV26IT` vérifie qu'elle est une condition d'index.
   - **Trois index (V26)** là où un propriétaire a beaucoup de lignes : `messages (conversation_id, created_at DESC, id
     DESC)` et `notifications (user_id, created_at DESC, id DESC)`, qui remplacent les index sur la seule colonne
     propriétaire (leurs préfixes stricts), et `users (created_at DESC, id DESC)` pour l'annuaire. Sans eux : 27 à 45 ms
     pour une page de notifications (les 50 000 lues puis triées), 28 à 54 ms pour une page de comptes (parcours
     séquentiel) ; avec : moins de 0,1 ms. Aucun index pour les demandes, les conversations, les devis et les files
     d'examen : déjà servis (`idx_devis_demande`, `idx_kyc_dossiers_statut`, `idx_disputes_statut`) ou petits par
     propriétaire. `idx_messages_created` reste (cohortes, ADR 0006).
   - **Ordre de fusion** : V26 suppose V25 (#95) appliquée avant elle en production. Si #32 était déployée avant #95,
     Flyway refuserait ensuite d'appliquer V25 « en retard » : merger #95 d'abord, ou renuméroter au moment de la PR.

## Conséquences

- **Domaine** : `domain.model.pagination` (`Pagination`, `Curseur`, `Tranche`), sans dépendance. **Application** : les
  neuf use cases de liste prennent une `Pagination` et rendent une `Tranche` ; leurs ports de sortie aussi.
  **Infrastructure** : deux requêtes par liste (première page, page après une position), bornées par `Limit`, l'ordre
  total écrit dans le JPQL ; `Tranches` forme la page. Les substituts en mémoire paginent avec `PagesEnMemoire`, écrit à
  part, qui compare les identifiants comme PostgreSQL (non signés) et non comme `UUID#compareTo`.
- **Règle pour la suite** : une nouvelle liste est paginée de la même façon (paramètres `taille`/`curseur`, réponse par
  `PaginationHttp.reponse`, ordre total date + identifiant) et entre dans `PaginationParcoursIT` et
  `RequetesParListeParcoursIT`.

### Ce qui change pour les clients (issues d'adaptation à créer)

Rien ne casse à la mise en production : chaque appel actuel reçoit un tableau. Ce qui change :

- **Mobile (`main` et PR #57)** :
  - historique (`page=0&size=50`) : reçoit désormais les **50 messages les plus récents**, toujours dans l'ordre
    chronologique : corrige l'affichage des conversations de plus de 50 messages et la confirmation des envois hors ligne
    de #57, sans rien changer. Pour remonter plus loin : renvoyer `X-Curseur-Suivant` dans `curseur` (et cesser d'envoyer
    `page`/`size`) ;
  - `mes-demandes`, `recues`, `conversations`, `notifications` : les **50 plus récents** au lieu de tout. Au-delà, rien
    ne s'affiche tant que le mobile ne suit pas l'en-tête (défilement infini). La copie hors ligne de #57 (« chaque
    lecture remplace la copie ») ne garde que la première page.
- **Web** :
  - `mes-demandes`, `recues`, `notifications`, `chat/conversations` : les 50 plus récents (même adaptation que le
    mobile) ;
  - **annuaire de l'administration (`GET /admin/users`)** : il recevait tous les comptes et faisait recherche, vues,
    compteurs et pagination **dans le navigateur** (`annuaire.model.ts`). Il ne recevra que les **50 inscriptions les plus
    récentes** : recherche et compteurs incomplets au-delà de 50 comptes. Adaptation minimale : lire toutes les pages en
    suivant l'en-tête (pages de 100) ; adaptation durable : recherche et filtres côté serveur (issue backend à créer) ;
  - **pièces d'identité (`GET /admin/kyc`, trois statuts)** : indexées par prestataire pour l'annuaire ; au-delà de 50
    dossiers d'un statut, les suivants seraient présentés comme « non soumis ». Même adaptation : suivre l'en-tête ;
  - `GET /demandes/{id}/devis` : 50 devis par page, le devis actif toujours dans la première ; aucun changement visible
    en pratique.
- **PR #96 (ouverte)** : `AdministrationParcoursIT.listeDesComptes` exige **tous** les comptes en une réponse
  (`hasSize(SELECT count(*) FROM users)`) : elle échouera une fois fusionnée avec #32 dès que la base des IT dépasse 50
  comptes. À adapter au moment de la fusion : lire toutes les pages (`support/PagesHttp.toutes`).

## Hors de cette décision

- **Profil public (`/users/{id}/profile`, `/users/me`)** : la liste des évaluations révélées et celle des services sont
  embarquées sans borne. Les évaluations ne croissent qu'avec de vraies prestations terminées ; les services, avec ce
  qu'un prestataire publie (aucune limite aujourd'hui). Les borner change ce qu'affichent les deux clients (les avis
  au-delà des N derniers disparaîtraient) et demande un endpoint paginé `GET /users/{id}/evaluations` : décision produit,
  issue à créer.
- **Synchronisation incrémentale (#101)** : elle lira « modifié depuis », dans l'ordre de modification (`updated_at` des
  demandes, qui change), pas dans l'ordre de création de ces listes. Elle réutilisera `Curseur` (date + identifiant) et le
  même en-tête, sur un ordre qui lui est propre.
