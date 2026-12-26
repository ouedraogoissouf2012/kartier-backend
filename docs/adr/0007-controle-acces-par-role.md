# ADR 0007 : contrôle d'accès par rôle sur les services et les demandes

- **Statut** : proposé, 2026-12-26 (#24), à valider par le propriétaire du dépôt (décisions marquées **[à valider]**)
- **Contexte** : hors administration, aucun endpoint d'écriture ne contrôlait le rôle. Un client pouvait publier un
  service, un prestataire ou un administrateur créer une demande, et le `prestataireId` d'une demande pouvait désigner
  n'importe quel compte, y compris un client (qui pouvait ensuite proposer des devis, #49) ou l'auteur lui-même. Le
  frontend et le mobile masquent ces actions selon le rôle, mais ce masquage se contourne. Trois rôles : `CLIENT`,
  `PRESTATAIRE`, `ADMIN`. Le rôle est écrit dans le jeton à la connexion (valable 24 h) ; **aucun endpoint ne change un
  rôle** (ADR 0006) ; l'état `actif` change, lui, à tout moment (`PUT /admin/users/{id}/toggle-actif`).

## Règle

Deux barrières, chacune à sa place.

1. **Le contrôleur filtre par le rôle du jeton** (`@PreAuthorize`) les endpoints réservés à un rôle : refus immédiat,
   sans requête ni use case, et contrat lisible sur l'endpoint et dans l'OpenAPI. Même mécanisme que l'administration,
   le KYC (#8) et les statistiques (#15, #17). Ce filtre n'est jamais la seule barrière d'une écriture.
2. **Le use case revérifie en base toute écriture dont le droit dépend du rôle** : le compte doit avoir le bon rôle
   **et** être actif. La base fait autorité : pendant les 24 h d'un jeton, le compte peut avoir été désactivé, ou son
   rôle modifié en base. Le use case est aussi la seule porte commune à tous les adaptateurs (HTTP aujourd'hui, USSD
   #42 demain) : une règle placée au contrôleur seulement ne protégerait que lui. Même règle que le KYC, les litiges
   (administrateur actif, #9), la heatmap et les cohortes. Coût : une lecture par clé primaire sur une écriture.

Ces deux créations **établissent le rôle de chaque partie** : un service appartient à un prestataire ; une demande
relie un client à un prestataire, ou à personne. Le rôle ne changeant jamais, ces invariants tiennent ensuite.

3. **Les actions sur une demande existante** (statut, devis, litiges, séquestre, suivi, revue) sont décidées par la
   **participation**, dans le domaine (#21, #49, #9, #5, #11, #7) : son client ou son prestataire, selon l'action. Pas
   de filtre de rôle ni de relecture du compte : le rôle d'un participant découle de la création, et un administrateur
   n'est jamais participant. Un filtre de plus n'apporterait rien pour les demandes créées après #24.
4. **Les listes de l'appelant** (`mes-demandes`, `recues`) : filtre du jeton seul. Elles ne rendent que les lignes où
   l'appelant est partie : quel que soit son rôle réel, il n'y voit rien d'autrui. La relecture en base n'y protégerait
   rien ; la révocation des comptes désactivés sur toutes les lectures est l'objet de #29.
5. **La recherche** (`GET /services/search`) reste ouverte à tout compte authentifié : c'est la lecture du catalogue,
   déjà limitée en base aux services disponibles de prestataires actifs (#13). La découverte sans compte relève de #77.

## Endpoints

| Endpoint | Rôle attendu | Contrôle | #24 |
|---|---|---|---|
| `GET /api/v1/services/search` | tout compte authentifié | jeton présent ; candidats filtrés en base (prestataire actif) | inchangé |
| `POST /api/v1/services` | PRESTATAIRE actif | jeton `PRESTATAIRE` + `CreateServiceService` (base) | **ajouté** |
| `POST /api/v1/demandes` | CLIENT actif ; `prestataireId` facultatif : PRESTATAIRE actif | jeton `CLIENT` + `CreateDemandeService` (base) | **ajouté** |
| `GET /api/v1/demandes/mes-demandes` | CLIENT | jeton `CLIENT` | **ajouté** |
| `GET /api/v1/demandes/recues` | PRESTATAIRE | jeton `PRESTATAIRE` | **ajouté** |
| `PUT /api/v1/demandes/{id}/statut` | client ou prestataire de la demande, selon la transition | `Demande.changerStatut` (#21) | inchangé |
| `POST /api/v1/demandes/{id}/devis` | prestataire de la demande | `Devis.proposer` (#49) | inchangé |
| `GET /api/v1/demandes/{id}/devis` | participant | `GetDevisDemandeService` | inchangé |
| `PUT /api/v1/devis/{id}/accepter`, `/refuser` | client de la demande | `Devis` (#49) | inchangé |
| `POST /api/v1/disputes` | participant | `Litige.ouvrir` (#9) | inchangé |
| `PUT /api/v1/disputes/{id}/escalate` | auteur ou partie mise en cause | `Litige.escalader` | inchangé |
| `PUT /api/v1/disputes/{id}/withdraw` | auteur | `Litige.retirer` | inchangé |
| `GET /api/v1/disputes/{id}`, `GET /api/v1/demandes/{id}/disputes` | participant, ou administrateur actif en base | `ConsulterLitigeService`, `ListerLitigesDemandeService` | inchangé |
| `GET /api/v1/demandes/{id}/sequestre` | participant | `Sequestre.exigerParticipant` (#5) | inchangé |
| `PUT /api/v1/demandes/{id}/sequestre/liberer` | client de la demande | `Sequestre.libererSurConfirmation` | inchangé |
| `POST /api/v1/tracking/{id}/position` | prestataire de la demande | `PositionSuivi.publier` (#11) | inchangé |
| `GET /api/v1/tracking/{id}/position`, abonnement STOMP au suivi | client de la demande | `PositionSuivi.exigerLeClient` | inchangé |
| `POST`, `GET /api/v1/demandes/{id}/review` | participant | `RevueDemande` (#7) | inchangé |
| `GET /api/v1/admin/demandes/{id}/dispute-status` | ADMIN, administrateur actif en base | jeton `ADMIN` + use case | inchangé |

## Réponses

| Cas | Réponse |
|---|---|
| Jeton d'un autre rôle | 403 « Accès refusé » (refus de `@PreAuthorize`) |
| Compte d'un autre rôle en base, ou absent de la base | 403 « Seul un prestataire peut publier un service » / « Seul un client peut créer une demande » |
| Compte du bon rôle, désactivé | 403 « Compte désactivé » (le rôle est contrôlé d'abord : un compte d'un autre rôle n'apprend pas qu'il est désactivé) |
| `prestataireId` inexistant, d'un client, d'un administrateur, d'un prestataire désactivé, ou du client lui-même | 403 « Prestataire inaccessible », le même dans tous les cas |

L'appelant est contrôlé **avant** le prestataire visé : un compte refusé n'apprend rien du compte qu'il vise. Rien n'est
écrit et personne n'est notifié avant que les deux contrôles aient réussi.

## Décisions

- **Un administrateur ne publie pas de service et ne crée pas de demande [à valider]** : l'administration n'est pas une
  activité de la place de marché ; un administrateur n'est jamais partie à une demande (il en arbitre les litiges).
- **Désactivé = refusé sur les deux créations** : même règle que le KYC. Un compte désactivé avec un jeton encore valide
  ne publie plus de service et ne crée plus de demande. La révocation sur tous les endpoints reste l'objet de #29.
- **`prestataireId` refusé en 403, avec un seul message [à valider]** : la requête est bien formée, c'est la cible qui
  n'est pas permise ; même convention que l'identifiant de demande dans le corps de `POST /disputes` (403 « Demande
  inaccessible »). Écartés : **404**, trompeur, car la ressource de l'URL (`/demandes`) existe et l'identifiant est
  dans le corps ; **400 ou 422**, qui décrivent une saisie invalide (et 422 n'est utilisé nulle part dans l'API). Un seul
  message pour tous les cas : un client ne doit pas apprendre si un identifiant désigne un compte client, un
  administrateur, un prestataire désactivé ou rien (même principe que #22, #49, #9). Le compte vérifié n'a pas à être
  `verifie` (badge, #26) : la vérification d'identité n'est pas une condition pour recevoir une demande.
- **Pas de verrou sur le compte** : le rôle ne change pas ; une désactivation qui survient juste après le contrôle
  équivaut à une désactivation juste après la création, et la désactivation ne retire ni les services ni les demandes
  existants (comportement inchangé).
- **Validation du corps avant le rôle du jeton** : Spring MVC résout et valide les arguments (`@Valid`, 400) avant
  d'appeler la méthode protégée par `@PreAuthorize`. Un jeton d'un autre rôle avec un corps invalide reçoit donc 400 ;
  rien n'est appelé ni écrit, et seule la forme du contrat, déjà publiée par l'OpenAPI, se révèle. Accepté.

## Écartés

- **`@PreAuthorize` seul** : pendant 24 h le jeton peut dire autre chose que la base, et un autre adaptateur ne passerait
  pas par le contrôleur.
- **Contrôle en base seul** : chaque requête d'un autre rôle coûterait une lecture, et le contrat ne se lirait plus sur
  l'endpoint ; incohérent avec l'administration et le KYC.
- **Règles d'URL dans `SecurityConfig`** (`requestMatchers(POST, "/api/v1/services").hasRole(...)`) : elles refuseraient
  avant la validation du corps, mais loin de leurs endpoints, et leur 403 est écrit par le filtre de sécurité, sans le
  corps d'erreur JSON uniforme de `GlobalExceptionHandler`.
- **Relire le compte dans chaque action sur une demande existante** : une requête de plus dans une douzaine de use cases,
  pour un cas qui ne peut venir que des données antérieures à #24 (ci-dessous).
- **Contrainte en base** (déclencheur qui vérifie le rôle des participants) : règle métier hors du domaine, premier
  déclencheur du schéma, et une donnée antérieure serait rejetée à sa première modification (500).

## Données antérieures

Avant #24, n'importe quel compte a pu publier un service ou créer une demande, et désigner n'importe quel compte comme
prestataire. Les services de non-prestataires n'apparaissaient déjà pas dans la recherche (#13). Une demande dont le
prestataire est un compte client laisse ce compte agir comme prestataire **sur cette demande** (point 3) ; elle
n'apparaît plus dans ses demandes reçues (point 4). **Aucune migration** ne les réécrit : une demande engagée (devis
accepté, fonds séquestrés, litige) demande une décision humaine, et Kartier n'est pas encore en production. La requête
d'audit est dans `docs/configuration.md` (« Après #24 »), à exécuter après déploiement.

## Conséquences

- Le frontend et le mobile n'appellent déjà ces endpoints que depuis l'espace du bon rôle (vérifié sur leurs `main` du
  2026-12-26) ; un 403 n'y apparaît que pour un appel hors rôle ou un compte désactivé.
- Tout nouvel endpoint réservé à un rôle suit la même règle : `@PreAuthorize` au contrôleur, et pour une écriture,
  relecture du compte (rôle et `actif`) dans le use case.
- `PUT /demandes/{id}/statut` sur une demande inconnue répond encore 500 : c'est #28, hors de ce correctif.
