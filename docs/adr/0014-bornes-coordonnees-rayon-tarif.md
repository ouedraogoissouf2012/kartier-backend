# ADR 0014 : bornes des coordonnées, du rayon de recherche et du tarif

- **Statut** : proposé, 2026-12-26 (#33), à valider par le propriétaire du dépôt (décisions marquées **[à valider]**)
- **Contexte** : l'audit du 2026-12-24 relevait que la recherche acceptait n'importe quels `lat`, `lon` et `rayon`, que le
  tarif d'un service n'avait aucune contrainte et que les coordonnées d'une demande n'étaient pas bornées. #66 (#13) avait
  déjà borné les coordonnées de la recherche et refusé un rayon non fini. Restait, mesuré sur le jar de `main` (2e83d8a) :
  - `POST /services` : un tarif négatif, nul ou décimal était enregistré ; au-delà de `DECIMAL(10,2)` (`1e12`), 500 ;
  - `POST /demandes` : toute latitude ou longitude était enregistrée, une seule des deux aussi, et même ±∞ (`1e400`, ou le
    texte `"Infinity"` que Jackson convertit) et `NaN` ;
  - une seule demande ouverte à `"latitude": "Infinity"` faisait répondre **500 au surge pricing** (`sin(±Infinity)` :
    « input is out of range ») ; la requête calcule la distance de chaque demande ouverte des 24 dernières heures, quel
    que soit le quartier demandé. La heatmap répondait 200 (demande comptée hors carte) ;
  - un rayon nul ou négatif était remplacé en silence par 5 km ; aucun rayon maximal.

## Décisions

1. **Le domaine est seul juge des valeurs**, par des objets valeur qu'on ne peut pas construire invalides :
   - `GeoLocation` (existant, #11) : latitude dans [-90, 90], longitude dans [-180, 180], valeurs finies, bornes incluses ;
     `GeoLocation.facultative(lat, lon)` pour une position facultative : les deux ou aucune.
   - `Demande` : `Builder#build()` refuse une position qui n'est pas une `GeoLocation` facultative valide. Aucune demande
     invalide ne peut exister, ni à la création ni à une nouvelle version (`changerStatut`).
   - `RayonRecherche` (existant, #13) : dans ]0, 50] km.
   - `Tarif` (nouveau) : un nombre entier de francs CFA de 1 à 10 000 000 ; `ServiceOffert` porte un `Tarif` ou `null`.
2. **Refus typés, un code par sujet** (ADR 0009) : `COORDONNEES_INVALIDES` (recherche, création de demande, suivi),
   `RAYON_RECHERCHE_INVALIDE`, `TARIF_INVALIDE` (nouveau). Messages en français, sans la valeur reçue.
3. **Contrôle précoce au contrôleur seulement pour le tarif**, comme le montant d'un devis (#49) : `@MontantEntier`,
   `@Min(Tarif.MIN_XOF)`, `@Max(Tarif.MAX_XOF)` (400 `VALIDATION_ECHOUEE` qui nomme la règle, avant toute lecture). Les
   bornes viennent du domaine, qui reste le contrôle de référence (défense en profondeur, `TARIF_INVALIDE`).
   **Pas d'annotation de bornes sur les coordonnées** : la recherche (#13) et le suivi (#11) les refusent par le domaine
   avec `COORDONNEES_INVALIDES` ; une annotation sur la demande aurait donné `VALIDATION_ECHOUEE` pour le même défaut, deux
   codes pour un sujet. Elles sont contrôlées après l'accès (un compte refusé n'apprend rien de sa saisie).
4. **La base garde les mêmes règles** (V27), contre toute écriture hors du domaine :
   - `services_offerts.tarif` devient `BIGINT` (francs entiers, comme `devis.montant_xof` et `transactions.montant_xof`),
     `CHECK (tarif BETWEEN 1 AND 10000000)`. Les bornes sont **aussi** dans la base, contrairement au devis : un `Tarif` relu
     est reconstruit (convertisseur JPA `TarifConverter`), il doit donc toujours être valide. Changer `Tarif.MAX_XOF`
     demande une migration ; `MigrationV27IT` échoue si les deux divergent.
   - `demandes` : `CHECK ((latitude IS NULL) = (longitude IS NULL))`, latitude et longitude dans leurs bornes (NaN et ±∞
     échouent à `BETWEEN` en PostgreSQL, comme dans `positions_suivi`, V18).
   - `quartiers` : mêmes bornes, rayon fini et positif ou nul (celui de `QuartierCarte`).
5. **Données existantes : la migration ne doit pas échouer** [à valider]. Chaque valeur corrigée est archivée avec son
   origine et son motif (`services_tarifs_corriges`, `demandes_positions_ecartees`, comme `evaluations_archivees`, V14) :
   - tarif hors de [1, 10 000 000] (nul, négatif, au-delà, NaN) → plus de tarif (prix à discuter), motif `HORS_BORNES` ;
     bornes jugées sur la valeur d'origine (0,5 FCFA n'est pas « 1 FCFA arrondi ») ;
   - tarif dans les bornes avec des centimes → arrondi au franc le plus proche (demi vers le haut), `DECIMALES_ARRONDIES` ;
   - position d'une demande seule, non finie ou hors bornes → plus de position, motif `COORDONNEE_SEULE`, `NON_FINIE` ou
     `HORS_BORNES` (archive supprimée avec la demande : c'est une donnée personnelle) ;
   - quartier invalide : référentiel écrit à la main, aucune correction automatique sûre. Contraintes posées `NOT VALID`
     (toute écriture nouvelle est contrôlée), validées dans la même migration s'il n'y a aucune ligne invalide ; sinon un
     avertissement (`RAISE WARNING`) les compte, à corriger puis `ALTER TABLE quartiers VALIDATE CONSTRAINT …`.

## Valeurs retenues

- **Rayon maximal : 50 km [à valider].** La recherche est « de proximité » : 50 km couvrent l'agglomération d'Abidjan
  d'un bout à l'autre (environ 41 km à vol d'oiseau entre les centres de Songon et de Bingerville). Les clients proposent
  au plus 20 km (web : 2, 5, 10, 20 ; mobile : 5). Le coût n'est pas l'argument principal : il est déjà borné (500
  candidats notés au plus, les plus proches ; 50 résultats rendus, #13), et la distance est calculée pour tous les
  quartiers quel que soit le rayon. Au-delà, la distance, normalisée par le rayon, ne départage plus les prestataires
  (35 % du score).
- **Rayon nul ou négatif : refusé (400) au lieu d'être remplacé par 5 km [à valider].** L'issue demande ]0, max] ; une
  valeur absurde remplacée en silence cache un défaut du client. Aucun client n'envoie un tel rayon (vérifié sur `main` du
  web et du mobile). Le rayon absent (ou vide) vaut toujours 5 km (`RayonRecherche.PAR_DEFAUT_KM`).
- **Tarif : 1 à 10 000 000 FCFA, zéro refusé [à valider].** « Prix à discuter » s'écrit sans tarif (`null`, affiché
  « À discuter » par le web et « Prix à discuter » par le mobile) ; un tarif 0 s'afficherait « 0 F CFA / h », ambigu avec
  la gratuité, que l'application ne connaît pas, et aucun devis ne peut valoir moins de 1 FCFA (`Devis.MONTANT_MIN_XOF`).
  Le formulaire web exige déjà `min = 1` (« Le tarif doit être supérieur à zéro »). Maximum : celui d'un devis
  (`Devis.MONTANT_MAX_XOF`, borne de vraisemblance) ; un tarif plus élevé annoncerait un prix qu'aucun devis ne pourrait
  proposer. Échelle : 0 (le franc CFA n'a pas de subdivision ; les deux clients affichent sans décimales).
- **Coordonnées : le globe entier, pas seulement la Côte d'Ivoire [à valider].** Rien dans le produit n'interdit une
  demande ou un quartier hors du pays (diaspora, frontière, tests) ; restreindre le globe serait une décision produit. Si
  elle est prise, ce sera une règle de plus du domaine (une zone de service), distincte de la validité d'un point.

## Formule de distance : risque mesuré

Mesuré sur PostgreSQL 15 (image des tests), sur une grille de 702 039 points (`tmp-back/issue-33/haversine`, script
reproductible) :

- l'**ancienne loi des cosinus** (`acos(…)`, avant #66) recevait un argument de 1 + 2,2e-16 au point même en 27 456
  points (dont 5,32° N, le centre d'Abidjan) : PostgreSQL refuse (« input is out of range »). **Risque avéré, déjà corrigé
  par #66** : plus aucun `acos` dans le code ;
- la **haversine actuelle** : aux antipodes, son argument (`a`) dépasse aussi 1 d'un ulp en 27 456 paires, mais `sqrt(a)`
  y retombe à exactement 1 : `asin` n'a jamais reçu plus de 1 (0 paire sur 702 039). `LEAST(1, …)` reste une défense sans
  coût. Distances des antipodes : entre 20 015,0866 et 20 015,0868 km (π × 6 371 = 20 015,0868) ;
- sur 30 millions de paires de **coordonnées valides**, `a` n'est jamais négatif : la racine carrée ne peut pas échouer ;
- avec une **latitude invalide** (au-delà de 90°, ce qu'une demande pouvait porter avant V27), `a` est négatif dans 5 200
  paires sur 16 380 (`sqrt` refusée), et `sin(±Infinity)` est refusé. **Les contraintes de V27 suppriment ce risque** ;
  `HaversinePointsExtremesIT` garde les points extrêmes (même point, antipodes, pôles, antiméridien, coordonnées répétées).

## Conséquences pour les clients

- **Tarif en réponse** : un entier (`15000`) au lieu d'un décimal (`15000.00`) dans `ServiceOffertResponse`,
  `ServiceTrouveResponse` et le profil. Le web (`nombreFacultatif`) et le mobile (`as num?`) lisent un nombre : inchangé.
- **Tarif en saisie** : décimal, nul, négatif ou au-delà de 10 000 000 → 400 avec un message qui nomme la règle. Le mobile
  accepte encore un tarif décimal ou négatif dans son formulaire (`double.tryParse`) et le web un décimal (`min = 1` sans
  pas entier) : à aligner côté clients pour un message avant l'envoi.
- **Rayon** : au-delà de 50 km ou nul → 400 `RAYON_RECHERCHE_INVALIDE` ; le commentaire du web « Le backend n'impose pas
  de maximum » devient faux.
- **Demande** : aucun client n'envoie encore de coordonnées (vérifié sur `main`) ; ils devront envoyer les deux ensemble.

## Ordre de fusion

V27 suit V25 (#95) et V26 (#102), pas encore fusionnées : cette PR se fusionne **après** elles (Flyway refuse ensuite une
version antérieure à la dernière appliquée, `outOfOrder` désactivé).
