# ADR 0009 : contrat des erreurs de l'API (codes stables, corrélation, journalisation)

- **Statut** : proposé, 2026-12-26 (#28), à valider par le propriétaire du dépôt (décisions marquées **[à valider]**)
- **Contexte** : `GlobalExceptionHandler` transformait toute exception sans gestionnaire dédié en **500, sans rien
  journaliser**. Les « introuvable » étaient des `RuntimeException` ou `IllegalArgumentException` génériques. Mesuré sur le
  jar de `main` (`5390aa3`, e2e de #28) : une route inconnue, une méthode non prise en charge, une demande inconnue
  (`PUT /demandes/{id}/statut`), un compte inconnu ou administrateur (`toggle-actif`, `toggle-verifie`), un profil inconnu,
  un quartier inconnu (`PUT /users/me`) et un caractère nul (U+0000) dans n'importe quel texte (six endpoints) répondaient
  500 ; aucune de ces erreurs n'apparaissait dans le journal (seules les erreurs SQL y laissaient une ligne de Hibernate,
  sans lien avec la requête). Les messages 409 nommaient les statuts techniques (« Une demande ne peut pas passer de
  ANNULEE à EN_COURS ») et les clients ne pouvaient distinguer les cas qu'en lisant ce texte.

## Règles

1. **Un refus prévisible n'est jamais un 500.** Le domaine et les use cases le lèvent en `RefusMetierException`, avec un
   `CodeRefus` stable. Le statut HTTP est celui de sa famille, traduite **une seule fois** par `GlobalExceptionHandler` :

   | Famille (`domain.exception`) | Statut | Exemples de codes |
   |---|---|---|
   | `SaisieInvalideException` | 400 | `DEVIS_INVALIDE`, `PERIODE_INVALIDE`, `QUARTIER_INCONNU` |
   | `AuthentificationRefuseeException` (#29, ADR 0010) | 401 | `IDENTIFIANTS_INVALIDES`, `SESSION_REVOQUEE` |
   | `AccesRefuseException` | 403 | `ACCES_REFUSE`, `COMPTE_DESACTIVE` |
   | `RessourceIntrouvableException` | 404 | `UTILISATEUR_INTROUVABLE`, `SEQUESTRE_INTROUVABLE` |
   | `ConflitException` | 409 | `TRANSITION_STATUT_INVALIDE`, `LITIGE_EN_COURS`, `MODIFICATION_CONCURRENTE` |
   | `DocumentKycTropVolumineuxException`, `MessageVocalTropVolumineuxException` | 413 | cas particuliers d'une saisie invalide |
   | `PublicationTropFrequenteException` | 429 | `PUBLICATION_TROP_FREQUENTE`, avec `Retry-After` |

   Un nouveau refus s'écrit dans une famille existante : aucun gestionnaire à ajouter. `ErreursArchitectureTest` fait
   échouer le build si une exception de `domain.exception` n'est pas un `RefusMetierException`, si un refus concret
   tombait dans le gestionnaire générique, ou si une classe lève une `RuntimeException`/`Exception` générique.
2. **Les refus de Spring gardent leur statut 4xx** : route inconnue 404, méthode 405 (avec `Allow`), format non acceptable
   406, type de contenu 415 (avec `Accept`), corps illisible, champ ou paramètre invalide ou manquant 400, `@PreAuthorize`
   403. Toute autre exception de Spring qui porte un statut 4xx (`org.springframework.web.ErrorResponse`) le garde.
3. **Toute autre erreur est une erreur interne** (invariant violé, donnée incohérente, panne) : `IllegalArgumentException`
   et `IllegalStateException` restent le moyen de signaler une erreur de programmation ; elles ne deviennent **jamais** un
   4xx, qui masquerait un défaut. Réponse 500 (ou le 5xx que porte une exception de Spring), journalisée en **ERROR avec la
   trace complète** et l'identifiant de corrélation : `Erreur interne 500 (correlationId=…) sur POST /api/v1/…`. Le corps
   ne contient que le message générique, le code et l'identifiant.
4. **Un seul format, toujours JSON.** Corps `ErrorResponse` : `status`, `code`, `message`, `timestamp`, `correlationId`.
   Les trois premiers champs existaient et gardent leur sens (rétrocompatible) ; `code` et `correlationId` sont ajoutés.
   Le type de contenu est fixé à `application/json` même si l'en-tête `Accept` l'exclut : sinon l'écriture du corps
   échouait, Spring renvoyait vers `/error`, que la sécurité refuse à une requête qui n'y porte plus de jeton, et le client
   recevait un 403 vide (mesuré sur `main` : `Accept: application/xml` → 403 au lieu de 406).
5. **Codes stables.** `CodeRefus` (domaine, 55 codes depuis #29) et `CodeErreurHttp` (couche HTTP, 14 codes) n'ont aucun nom commun ;
   l'OpenAPI publie leur réunion dans l'énumération du champ `code` (`DocumentationCodesErreur`, tirée des énumérations).
   Un code ne se renomme pas et ne change pas de sens ; en ajouter un n'est pas une rupture : un client traite un code
   inconnu selon le statut HTTP. Un code par motif de conflit (les clients y réagissent), un par ressource introuvable,
   un par sujet de saisie, deux pour l'accès (`COMPTE_DESACTIVE` appelle une déconnexion, `ACCES_REFUSE` non).
6. **Identifiant de corrélation** : un UUID tiré par le serveur pour chaque requête (`IdentifiantCorrelation`, premier
   filtre de la chaîne, avant la sécurité), renvoyé dans l'en-tête `X-Correlation-Id` de toute réponse (exposé au
   navigateur par CORS) et dans le corps de toute erreur, placé dans le contexte de journalisation (MDC) pendant le
   traitement : `logging.pattern.correlation` l'écrit sur chaque ligne de la requête, y compris celles de Hibernate.
7. **Messages présentables** : en français, rédigés pour l'utilisateur, sans nom de statut technique (libellés
   `StatutDemande.libelle()`, `StatutDevis`, `StatutKyc`, `StatutLitige`, `StatutSequestre`), sans jamais renvoyer une
   valeur reçue (identifiant, méthode, texte) ; seulement le nom du champ ou du paramètre et les valeurs acceptées.

## Décisions

- **`ErrorResponse` étendu plutôt que ProblemDetail (RFC 9457) [à valider]** : l'issue demandait RFC 9457, la mission un
  contrat rétrocompatible. Les deux clients lisent `message` et le statut (web : `messageErreurHttp` ; mobile :
  `_motifDuServeur`, Dio) ; RFC 9457 change le type de contenu (`application/problem+json`) et renomme `message` en
  `detail`. L'ajout de `code` et `correlationId` donne ce que RFC 9457 apporterait aux clients (un type d'erreur stable,
  une instance), sans rupture. Passage ultérieur possible sans casser personne : négociation sur
  `Accept: application/problem+json`, `type` = `urn:kartier:erreur:<code>`, `detail` = `message`, `instance` =
  identifiant de corrélation.
- **Demande inconnue sur `PUT /demandes/{id}/statut` : 403 « Demande inaccessible » [à valider]**, exactement le refus
  d'une demande d'autrui (anti-énumération, #22, ADR 0007), comme les devis, les litiges, le séquestre et le suivi. Le
  refus d'un non-participant passe de « Vous ne participez pas à cette demande » à « Demande inaccessible ». La revue
  (`/demandes/{id}/review`, 404/403) reste l'objet de #85.
- **Bascule d'un administrateur : 403 `ACCES_REFUSE` [à valider]**, « Le statut d'un administrateur ne peut pas être
  modifié ». La cible n'est pas permise pour cette action, quel que soit l'administrateur ; aucun changement d'état ne la
  rendrait possible (un rôle ne change pas, ADR 0007) : ce n'est pas un conflit (409). Même convention que « Prestataire
  inaccessible ».
- **Compte inconnu des bascules et du profil : 404 `UTILISATEUR_INTROUVABLE`.** Un administrateur voit tous les comptes ;
  le profil public d'un identifiant inconnu répondait 500 (#81) : seule cette partie de #81 est traitée ici (le rôle et les
  données de contact du profil public restent l'objet de #81).
- **Quartier inconnu dans `PUT /users/me` : 400 `QUARTIER_INCONNU` [à valider]**, vérifié par le use case
  (`VerifierQuartierPort`) avant l'écriture. L'identifiant est dans le corps : ce n'est pas l'adresse demandée (404), et
  la liste des quartiers est publique (pas de 403 anti-énumération).
- **Caractère nul refusé une fois pour toutes à la lecture du JSON** (`JsonSansCaractereNul`, module Jackson) : 400
  `VALIDATION_ECHOUEE` qui nomme le champ. PostgreSQL ne peut pas l'enregistrer ; un contrôle champ par champ aurait
  oublié les champs futurs. Les autres caractères de contrôle restent des règles de chaque champ, dans le domaine.
- **Limite de taille du conteneur : message de l'envoi visé (#60)**. Un message vocal envoyé par morceaux et refusé par le
  conteneur recevait le message de la pièce d'identité (« 5 Mo ») ; il reçoit celui du message vocal (« 2 Mo »), avec le
  même code que le refus du domaine. Ailleurs : `CONTENU_TROP_VOLUMINEUX`, message générique.
- **Journal** : un refus (4xx) en DEBUG, sans son message (il n'est pas une erreur du serveur, et un message peut contenir
  une adresse e-mail) ; une erreur interne en ERROR avec la trace ; un client déconnecté (« broken pipe ») n'est ni une
  erreur ni écrit.
- **Identifiant de corrélation tiré par le serveur ; celui du client ignoré** : il serait écrit tel quel dans le journal
  (lignes forgées, identifiants dupliqués). Si un mandataire inverse en amont en pose un, l'accepter demandera un format
  strict (UUID) : décision à reprendre à ce moment-là.

## Hors de cette décision (issues existantes)

- **#90** : sans jeton, la sécurité répond 403 vide avant tout contrôleur ; le pare-feu de Spring Security
  (`;` dans le chemin) aussi, par le même chemin `/error`. Inchangé ici.
- **500 restants, désormais journalisés** : e-mail valide de plus de 150 caractères à l'inscription (#79), conversation
  ouverte avec un prestataire inconnu (#84), tarif hors de `DECIMAL(10,2)` (#33), page de messages négative (#32), deux
  conversations sans demande (#47).

## Conséquences pour les clients

- **Web** : `messageErreurHttp` lit `message` pour tout 4xx : inchangé, les textes sont plus lisibles. Un 5xx peut afficher
  `correlationId` pour le support. `code` permet de réagir sans lire le texte (par exemple `COMPTE_DESACTIVE`).
- **Mobile** : `_motifDuServeur` lit `message` pour les 400 et 409 : inchangé. **Ce qui change** : le texte des 409 de
  transition (« Cette demande est annulée : son statut ne peut plus changer » au lieu de « Une demande ne peut pas passer
  de ANNULEE à EN_COURS ») et du refus d'un non-participant (« Demande inaccessible ») ; aucune logique du mobile ne lit ces
  textes (vérifié sur `main`), il les affiche. `ConflictFailure` peut désormais porter `code`.
