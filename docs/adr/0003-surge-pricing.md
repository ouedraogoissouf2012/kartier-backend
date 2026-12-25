# ADR 0003 : surge pricing, définition du ratio et portée indicative

- **Statut** : accepté, 2026-12-25 (#14)
- **Contexte** : #14 fixe les paliers (ratio demandes / prestataires > 3 → ×1,25, > 5 → ×1,50, > 10 → ×2,00, plafond ×2,50), le use case `ComputeSurgePricingUseCase` et la route `GET /api/v1/pricing/surge?quartier_id=X`. Elle ne dit ni quelles demandes et quels prestataires comptent, ni comment rattacher à un quartier une demande qui n'a que des coordonnées, ni que faire sans prestataire, ni à quoi s'applique la majoration. Le montant payé est celui du devis accepté, fixé par le prestataire (#49, #4).

## Définition du ratio

```
ratio = D / max(P, 1)
```

| Terme | Ce qui compte |
|---|---|
| D, demandes | statut `OUVERTE` (aucun prestataire engagé : la demande non servie), `created_at` dans [t − 24 h, t] bornes incluses, latitude **et** longitude renseignées, rattachée au quartier (ci-dessous) |
| P, prestataires | rôle `PRESTATAIRE`, compte actif, `quartier_id` = le quartier, au moins un service `disponible` ; chacun compté une fois. C'est la population que la recherche montre aux clients |
| t | l'horloge injectée (`HorlogeConfig`), tronquée à la microseconde, précision des `TIMESTAMP` |

- **Par quartier, toutes catégories confondues** : c'est le contrat de l'issue, et les volumes d'un quartier découpés par catégorie seraient trop faibles pour être significatifs. Un paramètre `categorie` facultatif pourra s'ajouter sans casser le contrat.
- **Fenêtre de 24 heures** : une demande de service de proximité attend une réponse dans la journée ; rien n'expire une demande ouverte, et une demande abandonnée ne doit pas majorer son quartier indéfiniment. Plus courte, la fenêtre ne verrait presque aucune demande aux volumes d'un quartier. Constante du domaine (`TensionQuartier.FENETRE`).

## Rattachement d'une demande à un quartier

La zone d'un quartier est le cercle de centre (`latitude`, `longitude`) et de rayon `rayon_km` (colonne de V1, 2 km par défaut), bord inclus, distances par la formule de haversine (sphère de 6 371 km). **Parmi les zones qui contiennent la demande, elle va au quartier dont le centre est le plus proche** ; à égalité de distance, au plus petit identifiant (ordre des UUID de PostgreSQL). Une demande compte ainsi pour un quartier au plus.

Écartés : le quartier le plus proche sans limite de distance (une demande à 50 km serait comptée), et toute zone qui la contient (une demande compterait deux fois dans les chevauchements).

Depuis #15, la règle est écrite une seule fois, dans la fonction SQL `quartier_de_rattachement` (V22), que la requête du surge et celle de la heatmap des demandes appellent toutes deux : la carte et le surge ne peuvent pas diverger (ADR 0004).

Limites : des cercles n'épousent pas les limites réelles des quartiers ; une demande hors de toute zone, ou sans coordonnées, ne compte nulle part, si bien que la couverture dépend du référentiel des quartiers et de leurs rayons ; l'offre est rattachée par le quartier **déclaré** du prestataire, la demande par la **géométrie**.

## Paliers et plafond

- **Paliers stricts** : un ratio égal au seuil ne le franchit pas (3 demandes pour 1 prestataire : ×1,00).
- **Arithmétique exacte** : un palier est franchi si `D > seuil × max(P, 1)`, comparé en `BigDecimal`, sans division ni `double`. Le multiplicateur est au centième ; le ratio renvoyé est arrondi au **centième supérieur**, si bien qu'il dépasse un seuil si et seulement si le ratio exact le dépasse.
- **Plafond ×2,50** : inatteignable avec la grille de l'issue (×2,00 au plus). Il est gardé comme **garde-fou** : si une grille future dépasse ×2,50, le multiplicateur est ramené au plafond et `plafonne` vaut vrai. La grille est validée à la construction : seuils et multiplicateurs strictement croissants (la majoration ne baisse jamais quand le ratio monte), multiplicateurs supérieurs à 1, valeurs au centième.

## Aucun prestataire disponible

Le dénominateur vaut au moins 1 : **sans prestataire, le ratio est celui d'un quartier qui en aurait un**. Jamais de division par zéro. Écartés :

- un ratio infini (×2,00 dès la première demande) : une demande isolée dans un quartier peu équipé suffirait à doubler l'indicateur ;
- aucune majoration sans prestataire : le départ du dernier prestataire ferait tomber la majoration, à rebours de la tension réelle.

La règle retenue garde la majoration monotone (plus de demandes ne la baisse jamais, plus de prestataires ne l'augmente jamais) et continue entre 1 et 0 prestataire.

## Portée : un indicateur, jamais appliqué automatiquement

Le multiplicateur est **renvoyé, pas appliqué** : aucun devis, aucun montant accepté, aucun paiement n'est modifié, rien n'est stocké. Raisons : le montant payé est celui du devis accepté (#49, #4), fixé librement par le prestataire ; majorer un devis après coup changerait un prix déjà accepté par le client ; une majoration appliquée par la plateforme exigerait que le client la voie et l'accepte avant de s'engager. Usages prévus : afficher la tension au client (« forte demande dans votre quartier »), la proposer au prestataire comme repère quand il chiffre un devis.

## Équité

- **Services essentiels** : en tant qu'indicateur, la majoration n'impose aucun prix. Avant toute application automatique, une décision produit devra exclure ou plafonner plus bas les catégories essentielles (plomberie d'urgence, électricité, gardiennage…).
- **Plafond dur** de ×2,50, quelle que soit la grille.
- **Transparence** : la réponse donne les comptes, le ratio, la fenêtre et toute la grille, pour que le client puisse comprendre la majoration.
- **Aucune personnalisation** : le multiplicateur ne dépend que du quartier et de l'instant, jamais du client (identité, historique, appareil) : deux clients du même quartier voient le même.
- **Quartiers peu équipés** : le plancher d'un prestataire évite qu'ils soient majorés au maximum dès la première demande. Une majoration durable y signale un manque de prestataires, à combler par le recrutement plutôt que par le prix.
- **Petits nombres** : 4 demandes pour 1 prestataire suffisent à ×1,25. Cette volatilité est acceptable pour un indicateur ; elle ne le serait pas pour un prix appliqué.

## Accès

Tout compte connecté (client, prestataire, administrateur) : le client pour la transparence, le prestataire pour chiffrer. Seuls des comptes agrégés par quartier sont exposés, aucune identité. Sans jeton : refusé (403, comportement actuel de l'API). `quartier_id` absent, vide ou qui n'est pas un UUID : 400 ; quartier inconnu : 404.

## Performance

Une seule requête `SELECT` par lecture (quartier, demandes, prestataires), dans la transaction en lecture seule du service (`BEGIN READ ONLY` / `COMMIT`) ; vérifiée par les statistiques de Hibernate dans `SurgePricingParcoursIT`. L'index partiel `idx_demandes_ouvertes_localisees_par_date` (V21) limite la lecture des demandes à celles de la fenêtre, au lieu de toutes les demandes ouvertes, que rien n'expire.

## Conséquences

- Un prestataire occupé (demande `EN_COURS`) compte comme disponible : sans durée d'intervention ni date d'acceptation fiable (#56), l'exclure le rendrait indisponible tant que sa demande n'est pas terminée.
- Une demande adressée à un prestataire précis compte comme les autres : elle attend toujours une réponse.
- Les dates sont des `TIMESTAMP` sans fuseau : la base et l'application doivent partager le même fuseau, comme pour V14 et V18.
- Aucune route ne liste les quartiers : les clients ne connaissent un identifiant de quartier que par un profil. Un référentiel public des quartiers est nécessaire pour exploiter la route.
