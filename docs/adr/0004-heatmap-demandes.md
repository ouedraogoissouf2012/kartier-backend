# ADR 0004 : heatmap des demandes, définitions et cache

- **Statut** : accepté, 2026-12-25 (#15)
- **Contexte** : #15 demande `GET /admin/analytics/heatmap?periode=7j` qui renvoie, par quartier, le nombre de demandes, la catégorie dominante et le taux de satisfaction, avec un cache en mémoire d'une heure. Le tableau de bord (kartier-frontend #11) dessine une carte Leaflet colorée par densité, filtrable par période et par catégorie. L'issue ne dit ni quelles périodes, ni quelles demandes, ni comment départager deux catégories, ni ce qu'est la satisfaction, ni comment le cache se comporte en concurrence.

## Contrat

`GET /api/v1/admin/analytics/heatmap?periode=7j|30j|90j`, rôle ADMIN du jeton **et** administrateur actif en base (#29, comme les litiges et le KYC). Par quartier du référentiel : nombre de demandes, répartition par catégorie, catégorie dominante, taux de satisfaction ; plus la fenêtre, la date du calcul, sa validité et les demandes hors carte.

## Définitions

| Terme | Définition |
|---|---|
| Période | Ensemble fermé `7j`, `30j`, `90j` (`PeriodeHeatmap`), écrit exactement ainsi ; toute autre valeur, absente ou vide comprise : 400 qui liste les valeurs acceptées sans renvoyer la valeur reçue |
| Fenêtre | Glissante, [calculeLe − durée, calculeLe], **bornes incluses**, durée en jours de 24 h ; `calculeLe` est l'instant de l'horloge injectée (`HorlogeConfig`) lu par le cache, à l'heure locale de son fuseau, tronqué à la microseconde (précision des `TIMESTAMP`) |
| Demande comptée | **Tous statuts** (`OUVERTE`, `EN_COURS`, `TERMINEE`, `ANNULEE`), `created_at` dans la fenêtre, latitude et longitude renseignées, rattachée à un quartier |
| Rattachement | La règle du surge pricing (ADR 0003) : parmi les zones (cercle `rayon_km`, bord inclus) qui contiennent la demande, le centre le plus proche, à égalité le plus petit UUID. **Une seule fonction SQL**, `quartier_de_rattachement` (V22), utilisée par les deux requêtes |
| Hors carte | Demandes de la fenêtre sans coordonnées, ou hors de toute zone : comptées à part (`couverture`), jamais sur un quartier |
| Catégorie dominante | La plus demandée ; à égalité, la première dans l'**ordre alphabétique du code** ; `null` pour un quartier sans demande |
| Taux de satisfaction | Part des notes de **4 ou 5 étoiles** parmi les notes **données par le client au prestataire**, **révélées** dans la fenêtre (`revealed_at` dans [début, calculeLe]), sur les demandes rattachées au quartier, quelle que soit leur date de création. Publié à partir de **5 notes**, sinon `NON_CALCULE` avec le seul nombre de notes. En %, au dixième, la moitié vers le haut |

## Décisions

- **Ensemble fermé de périodes** : chaque période est une entrée du cache (clé bornée : trois entrées au plus, impossible à saturer par des paramètres arbitraires), et deux cartes de même période se comparent d'un jour à l'autre. 7, 30 et 90 jours : semaine, mois, trimestre. Une seule écriture par période : une même carte n'a qu'une adresse.
- **Tous les statuts** : la carte mesure la demande **exprimée**, à la date où elle l'est. Une demande annulée est souvent une demande **non servie** (aucun prestataire disponible) : l'exclure effacerait de la carte les quartiers mal desservis, ceux qui comptent le plus pour le recrutement. Compter par statut ferait aussi bouger le passé : une demande annulée sortirait après coup d'une fenêtre déjà affichée. Le surge, lui, mesure la tension **présente** et ne compte que les demandes ouvertes des 24 dernières heures : même rattachement, autre mesure.
- **Ordre alphabétique pour l'égalité** : arbitraire mais stable (il ne dépend ni de l'ordre de lecture de la base ni de l'ordre de déclaration de l'énumération, qui peut changer) et reproductible par un client à partir de la répartition, qui montre les ex æquo. Écarté : l'ordre de déclaration de `CategorieService` (un réordonnancement changerait les cartes).
- **Répartition par catégorie** renvoyée en entier : c'est l'« agrégation par quartier et catégorie » du titre de l'issue, et le filtre par catégorie du tableau de bord (kartier-frontend #11) se fait sans autre requête.
- **Notes révélées dans la fenêtre**, pas notes des demandes créées dans la fenêtre : une note n'existe qu'après la clôture, et n'est révélée qu'à la seconde note ou 72 h après ; sur 7 jours, presque aucune demande créée dans la fenêtre n'aurait de note révélée. La carte décrit donc ce qui s'est passé pendant la période : demandes exprimées, satisfaction exprimée. Seules les notes **révélées** à l'instant du calcul comptent (double aveugle, #7) ; seules celles du **client** sur le prestataire mesurent la satisfaction (la note du prestataire sur le client mesure autre chose).
- **Seuil de 4 étoiles** : sur une échelle de 1 à 5, 4 et 5 sont les deux notes favorables (définition usuelle d'un taux de satisfaction) ; 3 est neutre.
- **Seuil de 5 notes** (le Trust Score en demande 3 par métrique) : un taux de quartier se compare aux autres sur une carte ; à 3 notes un seul client le fait varier de 33 points, à 5 de 20.
- **Tous les quartiers**, même sans activité : zéro est une information sur une carte. Ordre déterministe : du plus demandé au moins demandé, puis par nom, puis par identifiant.

## Données personnelles

Des **agrégats seulement** : aucun identifiant d'utilisateur, aucune coordonnée de demande (la requête ne rend que des comptes ; la position d'un quartier est celle de son centre, donnée de référence publique). Accès réservé aux administrateurs actifs.

- **Taux de satisfaction** : seuil de petits effectifs de 5 notes. En dessous, ni le taux ni le nombre de notes favorables ne sont publiés, seulement le nombre de notes : la note d'un client isolé ne se lit pas dans le taux (sinon, une seule note révélée donnerait 0 % ou 100 %, et le prestataire concerné saurait qui l'a notée). Limite connue : un taux de 0 % ou 100 % sur 5 notes dit encore que les 5 clients étaient tous satisfaits ou tous insatisfaits (homogénéité), ce qu'aucun seuil ne supprime.
- **Comptes de demandes** : **aucun masquage** des petits effectifs. Un compte de demandes par quartier, catégorie et période ne porte aucun attribut d'une personne au-delà de « quelqu'un, dans cette zone, a demandé un service de cette catégorie » ; les catégories (plomberie, ménage, cours…) ne sont pas des données sensibles ; les lecteurs sont des administrateurs, qui disposent déjà des données individuelles. Masquer les comptes de 1 à 4 effacerait en revanche les signaux faibles que la carte doit montrer (un quartier où la demande apparaît, un quartier mal desservi). À revoir si la carte est un jour montrée hors de l'administration (partenaires, public) : il faudra alors masquer les petits comptes par catégorie.

## Cache

Port `CacheHeatmapPort`, implémentation `CacheHeatmapMemoire` (infrastructure), **sans bibliothèque** : trois entrées au plus, et le besoin (expiration sur l'horloge injectée, un calcul à la fois par clé) tient en quelques dizaines de lignes vérifiables. Caffeine apporterait éviction par taille, statistiques et rafraîchissement asynchrone, dont rien ne sert ici, et lirait son propre temps (un `Ticker`) qu'il faudrait raccorder à l'horloge.

| Sujet | Règle |
|---|---|
| Clé | La période : un emplacement par valeur de `PeriodeHeatmap`, créé au démarrage, table jamais modifiée ensuite |
| Expiration | Servie tant que l'horloge injectée est dans [calculeLe, calculeLe + durée de vie[ ; à l'échéance exacte, recalcul. Une horloge revenue avant `calculeLe` (réglage de l'heure système) rend l'âge inconnu : recalcul |
| Durée de vie | `kartier.analytics.heatmap.duree-cache` (`KARTIER_HEATMAP_DUREE_CACHE`), ISO-8601, **une heure par défaut** (l'issue), de 1 s à 24 h, sinon refus de démarrer. Réglable pour l'exploitation, et pour observer l'expiration sur le vrai jar sans attendre une heure |
| Concurrence | Lecture sans verrou de l'entrée (champ `volatile`, objet immuable : jamais de données partielles) ; à défaut d'entrée valable, un verrou par période : le premier appelant calcule, les autres l'attendent et reçoivent son résultat. Les périodes ne s'attendent pas entre elles |
| Erreur | Un calcul en erreur ne remplace rien et remonte à l'appelant ; une heatmap expirée n'est jamais resservie |
| Date | La réponse porte `calculeLe` (fin de la fenêtre) et `valableJusqua` |
| Accès | L'administrateur est vérifié en base **avant** le cache, à chaque appel : une heatmap en cache n'est jamais servie à un compte désactivé |

## Performance

- **Un calcul = deux requêtes** : l'administrateur (clé primaire) et une seule requête d'agrégation (quartiers, demandes par catégorie, demandes hors carte, notes) ; **une lecture servie par le cache = une requête** (l'administrateur). Indépendant du nombre de quartiers, de demandes et de notes : statistiques de Hibernate dans `HeatmapParcoursIT`.
- **Index V22** : `idx_demandes_par_date (created_at)` (l'index partiel de V21 ne contient que les demandes ouvertes), `idx_evaluations_par_revelation (revealed_at)` et `idx_quartiers_par_latitude (latitude) INCLUDE (longitude, rayon_km, id)` ; `ActiviteQuartiersPersistenceAdapterIT` vérifie que la requête peut être servie par eux, ce qui prouve aussi que la fonction de rattachement est insérée dans la requête.
- **Rattachement** : c'est le coût dominant (une recherche du quartier par demande de la fenêtre). La fonction de V22 est une fonction ensembliste SQL « inlinable » (PostgreSQL l'insère dans la requête appelante) et ne mesure la distance qu'aux quartiers d'une **bande de latitude** : une distance sur la sphère est au moins R × |Δlatitude|, donc seuls les centres à moins de `max(rayon_km) / 111` degrés de latitude peuvent contenir le point (condition nécessaire, élargie par l'arrondi de 111,19 à 111 km par degré, jamais rétrécie). Pas de bande de longitude : elle devrait traiter l'antiméridien et les pôles.
- **Mesures** (PostgreSQL 15 jetable, 300 quartiers de 0,8 à 2 km de rayon sur 22 × 28 km, 100 000 demandes sur 120 jours dont 2 % sans coordonnées, 25 125 notes ; `EXPLAIN (ANALYZE, BUFFERS)` de la requête réelle, 3 exécutions) :

| Période (demandes dans la fenêtre) | Fonction scalaire, sans bande | Fonction retenue |
|---|---|---|
| 7j (5 953) | 0,86 à 0,92 s | **0,22 s** |
| 30j | 3,7 à 3,8 s | **1,2 à 1,3 s** |
| 90j (75 126) | 7,9 à 8,4 s | **2,4 à 2,5 s** |

  La requête du surge garde sa latence (1,1 à 1,3 ms avant et après, même résultat), et sur ce volume les deux écritures de la règle (le `NOT EXISTS` du surge avant V22, la fonction partagée) rattachent les mêmes 23 299 demandes ouvertes aux mêmes quartiers, pour chacun des 300 quartiers.
- **Limite** : le coût reste proportionnel au nombre de demandes de la fenêtre (environ 30 µs par demande à ce volume). Avec le cache, il est payé au plus une fois par heure, par période et par instance, mais la première lecture d'une période attend le calcul (2,5 s pour 90 jours à 830 demandes par jour). Au-delà de quelques centaines de milliers de demandes par trimestre, il faudra un index spatial (PostGIS) ou un rattachement enregistré avec la demande, décision qui touche aussi le surge.

## Conséquences

- La requête du surge (#14) appelle désormais les fonctions de V22 ; elle garde, avant l'appel, le filtre `distance_km(…) <= rayon_km` du quartier lu (condition nécessaire du rattachement, bon marché) pour ne chercher le rattachement que des demandes proches. Mêmes résultats : `TensionQuartierPersistenceAdapterIT` inchangé, et `ActiviteQuartiersPersistenceAdapterIT` compare la carte et le surge quartier par quartier sur la même géométrie (chevauchement, égalité de distance, rayon propre, hors zone).
- Chaque instance a son propre cache : deux instances peuvent servir des calculs d'âges différents (au plus une heure chacun). Un cache partagé remplacerait l'implémentation du port sans toucher au use case.
- Le service lit dans une transaction en lecture seule, comme les autres lectures : un appelant qui attend le calcul d'une période en cours garde sa connexion ouverte jusqu'au résultat. Leur nombre est borné par celui des administrateurs qui lisent la même période au même instant ; le calculateur, lui, a déjà sa connexion, ce qui exclut tout interblocage avec le pool.
- Comme pour le surge : des cercles n'épousent pas les limites réelles des quartiers, et la couverture dépend du référentiel ; `couverture` le rend visible. Dates en `TIMESTAMP` sans fuseau : la base et l'application doivent partager le même fuseau.
