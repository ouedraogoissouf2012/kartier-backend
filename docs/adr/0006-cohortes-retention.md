# ADR 0006 : rétention des cohortes, définitions et calcul

- **Statut** : proposé, 2026-12-25 (#17), à valider par le propriétaire du dépôt (décisions marquées **[à valider]**)
- **Contexte** : #17 demande `GET /admin/analytics/cohorts` qui renvoie les cohortes par mois et le pourcentage d'actifs à J+30, J+60 et J+90, un utilisateur étant actif s'il a « au moins 1 interaction en 30 jours », avec des tests sur des jeux de données cohérents. L'écran d'administration (kartier-frontend #13) dessine une heatmap ou des courbes, filtrées par période et par type d'utilisateur (client, prestataire). L'issue ne dit ni ce qu'est une interaction, ni sur quels 30 jours elle se mesure, ni que faire d'une cohorte trop récente, ni quels comptes forment une cohorte. **Kartier n'enregistre pas les connexions** : aucune table, aucune colonne ne date une ouverture de session.

## Contrat

`GET /api/v1/admin/analytics/cohorts?depuis=AAAA-MM&jusqua=AAAA-MM`, rôle ADMIN du jeton **et** administrateur actif en base (#29, comme la heatmap). Les deux mois sont facultatifs : `jusqua` vaut le mois en cours, `depuis` les 12 mois qui finissent à `jusqua`.

```json
{
  "depuis": "2026-08", "jusqua": "2026-09", "calculeLe": "2026-12-25T10:00:00.123456", "valableJusqua": "2026-12-25T11:00:00.123456",
  "regles": { "fenetreActiviteJours": 30,
              "jalons": [ {"jalon": "J30", "debutJours": 0, "finJours": 30}, {"jalon": "J60", "debutJours": 30, "finJours": 60},
                          {"jalon": "J90", "debutJours": 60, "finJours": 90} ] },
  "cohortes": [
    { "mois": "2026-08",
      "ensemble":     { "inscrits": 12, "retention": [ {"jalon": "J30", "statut": "MESUREE", "observableLe": "2026-10-01T00:00:00", "actifs": 6, "taux": 50.0}, … ] },
      "clients":      { "inscrits": 10, "retention": [ … ] },
      "prestataires": { "inscrits": 2,  "retention": [ … ] } },
    { "mois": "2026-09", …
      "clients": { "inscrits": 3, "retention": [ …, {"jalon": "J90", "statut": "EN_COURS", "observableLe": "2026-12-30T00:00:00", "actifs": null, "taux": null} ] } }
  ]
}
```

Le filtre par type d'utilisateur de l'écran se fait sans autre requête : chaque cohorte porte ses trois segments. Le filtre par période est la plage `depuis`/`jusqua`.

## Définitions

| Terme | Définition |
|---|---|
| Cohorte | Les comptes `CLIENT` et `PRESTATAIRE` dont l'inscription (`users.created_at`) tombe dans un mois civil, à l'heure locale sans fuseau du schéma. **Comptes désactivés compris** ; **administrateurs exclus** (`UserRole.estOuvertALInscription`) |
| Segments | `ensemble`, `clients`, `prestataires`, selon le rôle du compte (aucun endpoint ne change un rôle, et le schéma n'en garde pas l'historique) |
| Interaction | Une ligne de la vue `activites_utilisateurs` (V24) : une action faite par l'utilisateur lui-même, enregistrée avec son auteur et sa date (liste ci-dessous) |
| Actif à J+N | Au moins une interaction dans les 30 jours qui précèdent J+N : **[inscription + N − 30 jours, inscription + N jours[**, en jours de 24 h, à la microseconde. Les trois fenêtres sont contiguës et disjointes : [J, J+30[, [J+30, J+60[, [J+60, J+90[ |
| Observable | Un jalon se mesure pour une cohorte à partir du **1er du mois suivant à minuit + N jours** (`observableLe`) : la fenêtre de son dernier inscrit possible est alors close |
| Statut | `MESUREE` (actifs et taux) ; `EN_COURS` (pas encore observable : **ni actifs ni taux, jamais 0 %**) ; `SANS_INSCRIT` (observable, segment vide). Une cohorte du mois en cours est toujours `EN_COURS` |
| Taux | `100 × actifs / inscrits`, en %, au dixième, la moitié vers le haut, en décimal exact. Le taux de l'ensemble est celui de la **somme des effectifs**, pas la moyenne des taux des segments |
| Plage | Une cohorte par mois de `depuis` à `jusqua`, du plus ancien au plus récent, **même sans inscrit** ; au plus 24 mois ; `jusqua` au plus le mois en cours ; pas avant `2000-01`. Sinon 400 (le message ne renvoie jamais la valeur reçue) |
| Instant du calcul | L'horloge injectée (`HorlogeConfig`), à l'heure locale de son fuseau, tronquée à la microseconde : elle fixe le mois en cours et ce qui est observable |

### Interactions comptées

| Nature | Auteur | Date |
|---|---|---|
| `DEMANDE_CREEE` | client de la demande | `demandes.created_at` |
| `MESSAGE_ENVOYE` | auteur du message (texte ou vocal) | `messages.created_at` |
| `DEVIS_PROPOSE` | prestataire du devis | `devis.propose_le` |
| `DEVIS_REPONDU` | client de la demande (seul à pouvoir accepter ou refuser, `Devis`) | `devis.cloture_le` des devis `ACCEPTE` ou `REFUSE` |
| `EVALUATION_DONNEE` | évaluateur | `evaluations.created_at` (soumission, pas révélation) |
| `SERVICE_PUBLIE` | prestataire | `services_offerts.created_at` |
| `KYC_SOUMIS` | prestataire | `kyc_dossiers.soumis_le` (dernière soumission seulement) |
| `LITIGE_OUVERT`, `LITIGE_RETIRE` | auteur du litige | `ouvert_le` ; `clos_le` d'un litige `CLOSED` (retrait) |
| `LITIGE_ESCALADE` | la partie qui a demandé la médiation ou l'arbitrage : l'auteur, ou le défendeur (l'autre participant de la demande) | `mediation_le`, `arbitrage_le` |
| `PAIEMENT` | client du séquestre | `transactions.encaisse_le` (confirmation du prestataire de paiement, #4) |
| `PRESTATION_CONFIRMEE` | client du séquestre | `clos_le` d'une libération `CONFIRMATION_CLIENT` |

**Écartés**, faute d'auteur ou de date fiable : les changements de statut d'une demande (`updated_at` ne garde que la dernière modification, et une annulation peut venir des deux parties), la création d'une conversation (par l'un ou l'autre), les modifications de profil (`users.updated_at` bouge aussi quand un administrateur agit sur le compte), les notifications lues (sans date), les positions de suivi (effacées au plus tard 4 h après réception, #11), les évaluations archivées par V14 (écrites sans contrôle avant #25), les décisions des administrateurs, les libérations automatiques et les règlements (faits par Kartier, pas par l'utilisateur).

## Décisions

- **Une interaction est une action, pas une connexion [à valider]** : faute de trace des connexions, c'est la seule mesure possible sur les données existantes, et c'est la plus juste pour une place de marché, dont la rétention se lit dans ce que les gens y font (demander, chiffrer, échanger, payer, noter) plutôt que dans l'ouverture de l'application. Écarté : ajouter un journal des connexions. Il ne mesurerait rien avant son déploiement, ajouterait une donnée personnelle par utilisateur et par jour (durée de conservation à fixer), et compterait comme actif quelqu'un qui ouvre l'application sans rien y faire. S'il faut un jour la rétention « par usage », un journal d'activité quotidien (une ligne par utilisateur et par jour, écrite à l'authentification) s'ajouterait à la vue sans toucher au calcul.
- **Une vue SQL comme définition unique** : `activites_utilisateurs` (V24) liste les interactions, chacune avec son auteur, sa date et sa nature. Le calcul des cohortes ne connaît qu'elle ; une nouvelle action se compte en remplaçant la vue dans une nouvelle migration, et la définition d'« actif » est versionnée avec le schéma. Une colonne lue par la vue ne peut plus changer de type ou disparaître sans recréer la vue (PostgreSQL le refuse) : la définition ne change jamais par accident. Écarté : la liste dans la requête Java (invisible depuis la base, non réutilisable par une autre mesure ou par un outil d'analyse).
- **Seulement les auteurs certains** : une action dont l'auteur est déduit d'une règle du domaine n'est comptée que si la règle ne laisse aucun doute (un devis n'est accepté que par le client, un litige n'est escaladé que par l'une de ses deux parties). Mieux vaut un actif manqué qu'un actif inventé : une fausse interaction gonflerait la rétention sans qu'on puisse le voir.
- **Fenêtres de 30 jours qui précèdent le jalon [à valider]** : lecture littérale de l'issue (« actif = au moins 1 interaction en 30 jours », mesuré « à J+30 / J+60 / J+90 »). Conséquence : J+30 couvre les 30 premiers jours, et mesure surtout l'activation ; J+60 et J+90 mesurent le retour. Écartés : l'activité « le jour J+N » (trop rare pour une place de marché où l'on a besoin d'un service quelques fois par an), l'activité cumulée depuis l'inscription (toujours croissante, elle ne dit pas qui revient), la fenêtre qui *suit* le jalon (J+90 demanderait 120 jours de recul).
- **`EN_COURS` plutôt qu'une mesure partielle** : avant `observableLe`, une partie des inscrits du mois n'a pas eu ses 30 jours ; publier un taux le sous-estimerait (afficher 0 % est exactement l'erreur à éviter). La date d'observation est donnée : l'écran peut l'afficher (« disponible le … »). Écarté : un taux sur les seuls inscrits déjà arrivés au jalon (biaisé vers le début du mois, et mélangé aux taux définitifs sur un même graphique).
- **Comptes désactivés compris** : sinon la désactivation d'un compte modifierait après coup une cohorte passée, et le départ (ou l'exclusion) d'un utilisateur, qui fait partie de ce que la rétention mesure, disparaîtrait des chiffres.
- **Toutes les cohortes de la plage, même vides** : l'axe d'un graphique de cohortes est continu ; `SANS_INSCRIT` distingue « personne » de « 0 % ».
- **Plage bornée [à valider]** : 24 mois au plus (le calcul lit les inscrits de la plage, et deux ans suffisent à comparer une saison d'une année sur l'autre) ; pas de mois futur (une cohorte future n'existe pas, la demander trahit une erreur du client, par exemple un mois décalé, qu'une réponse vide masquerait) ; pas avant 2000-01 (Kartier n'existait pas ; aucune date ambiguë n'est envoyée à la base).
- **Aucun masquage des petits effectifs [à valider]** : comme les comptes de demandes de la heatmap (ADR 0004), les lecteurs sont des administrateurs qui ont déjà accès aux comptes ; masquer les cohortes de moins de N inscrits effacerait les premiers mois d'une plateforme qui démarre. Les effectifs (`inscrits`, `actifs`) sont toujours donnés à côté du taux : l'écran peut signaler une cohorte trop petite pour être interprétée. À revoir si ces chiffres sortent un jour de l'administration.
- **Cache d'une heure [à valider]** : voir Cache et Performance.

## Données personnelles

Des **comptes seulement** : la requête ne rend que des effectifs par mois et par rôle, aucun identifiant d'utilisateur ne sort de la base. Limite connue : une cohorte d'un seul inscrit dit aux administrateurs si cette personne est revenue ; ils ont déjà accès à ses demandes et à son compte.

## Calcul

- **Un calcul = deux requêtes** : l'administrateur (clé primaire), puis une seule requête d'agrégation (`CohortesJpaRepository`) qui rend une ligne par mois et par rôle ; **une lecture servie par le cache = une requête** (l'administrateur). Indépendant du nombre d'inscrits et d'interactions : statistiques de Hibernate dans `CohortesParcoursIT`.
- **Formulation retenue** : jointure des inscrits de la plage avec la vue, avec, en plus des bornes de chaque inscrit ([inscription + début de J30, inscription + fin de J90[), des bornes de dates **constantes** (début de la plage + début de J30, fin de la plage + fin de J90) : redondantes, mais poussées dans chaque branche de la vue, elles laissent PostgreSQL choisir entre interroger, pour chaque inscrit, l'index de chaque branche, et lire une fois les interactions de la période, jointes par hachage. Les fenêtres et les rôles viennent du domaine (`JalonRetention`, `UserRole.estOuvertALInscription`) : la requête n'en écrit aucun, et `EffectifsCohortesPersistenceAdapterIT` place ses dates aux bornes calculées par `JalonRetention`.
- **Aucun index ajouté** : la requête lit les interactions de la période en bloc (lecture séquentielle, ou par les index de dates existants `idx_demandes_par_date` et `idx_messages_created` sur une plage courte). Des index (utilisateur, date) ont été mesurés : ils rendaient supportables les formulations par inscrit (voir Performance), mais le plan retenu ne s'en sert pas ; ils n'auraient ajouté qu'un coût d'écriture sur cinq tables très écrites. Pas d'index sur `users.created_at` non plus : la table est lue une fois par calcul, petite devant les interactions.

## Performance

Mesures sur un jeu réaliste, sur PostgreSQL 15 jetable (Docker, 768 Mo) : **60 000 inscrits** sur 24 mois (10 % de prestataires), 116 271 demandes, 639 093 messages, 58 123 devis, 81 289 notes, 34 574 séquestres, 8 996 offres, 2 911 dossiers KYC, 1 182 litiges, soit **983 750 interactions** ; `EXPLAIN (ANALYZE, BUFFERS)` de chaque formulation. Le poste de mesure était **saturé** (0,3 à 1,4 Go de mémoire libre, plusieurs agents en parallèle, WSL qui tombait) : les temps absolus sont surestimés et bruités (une lecture séquentielle des 60 000 inscrits a pris jusqu'à 8 s, deux exécutions identiques ont varié du simple au quadruple). Le **nombre de pages lues** (`Buffers`), indépendant du poste, sert de comparaison.

| Formulation (12 mois ≈ 29 600 inscrits ; 24 mois = 60 000) | 12 mois | 24 mois | Pages lues (12 mois) |
|---|---|---|---|
| Trois `EXISTS` par inscrit, index (utilisateur) seuls (avant V24) | > 180 s (interrompu) ; 166 s avant la vue révisée | — | — |
| Trois `EXISTS` par inscrit (F1), index (utilisateur, date) | 42 s, puis 10,7 s | 73,6 s ; 27,1 s ; 21,2 s | 2,30 M |
| Une sous-requête latérale par inscrit sur ses 90 jours (F2), index (utilisateur, date) | 12,0 s, puis 6,8 s | 17,3 s ; 18,0 s | 1,42 M |
| Jointure sans bornes constantes (F3 : toutes les interactions) | 6,5 s, puis 8,5 s | — | 0,48 M |
| Jointure avec bornes constantes, vue avec barrière `OFFSET 0` | 8,3 s à 10,3 s | 15,8 s à 16,2 s | 0,49 M |
| **Retenue** : jointure avec bornes constantes, vue sans barrière | **0,91 s, puis 0,82 s** (1 mois : 1,65 s, puis 0,40 s) | **2,17 s, puis 1,68 s** | **0,022 M** |

- **Formulations par inscrit écartées** : avec l'index (auteur) seul, PostgreSQL croisait, pour chaque inscrit, l'index des messages par auteur avec celui des messages par date (`idx_messages_created`) : il parcourait à chaque fois tous les messages de la fenêtre de 30 jours (environ 3 000 lignes), 166 s pour 12 mois. Des index (utilisateur, date) ramenaient chaque interrogation à une descente d'index (lignes F1 et F2 du tableau, mesurées avec eux) ; mais 12 branches interrogées pour chaque inscrit lisent encore 60 à 100 fois plus de pages que la lecture en bloc retenue, qui n'a besoin d'aucun d'eux.
- **Pourquoi pas de barrière** : une première version lisait le défendeur d'un litige à partir des demandes de l'utilisateur, derrière une barrière `OFFSET 0`, pour qu'une interrogation par inscrit ne joigne pas toute la table des litiges par hachage. Dans une lecture d'ensemble (le chemin que PostgreSQL choisit dès que la plage compte quelques milliers d'inscrits), cette barrière impose 116 271 boucles par branche : environ 350 000 des 490 000 pages lues, quelle que soit la plage (un mois coûtait autant que douze). Sans elle, les deux branches se joignent par hachage.
- **Plan retenu** : PostgreSQL lit en parallèle les interactions de la période dans chaque branche de la vue (les bornes constantes y sont poussées), les joint par hachage aux inscrits de la plage, puis agrège ; environ 20 000 pages pour 1, 12 ou 24 mois sur ce jeu, contre 1,4 à 2,3 millions pour les interrogations par inscrit. Ces mesures ont été faites avec les index (utilisateur, date) présents : le plan retenu ne s'en servait pas, les retirer ne le change pas. `EffectifsCohortesPersistenceAdapterIT` vérifie que les bornes constantes atteignent les 12 branches de la vue.
- **Résultats identiques** : sur 12 mois du jeu de mesure, la formulation retenue et la définition directe (F1, trois `EXISTS`) rendent les mêmes 24 lignes (mois × rôle) ; la vue sans barrière rend exactement les mêmes 983 750 lignes que la vue avec barrière (`EXCEPT ALL` vide dans les deux sens), et la requête retenue les mêmes 24 lignes sur l'une et l'autre.
- **Coût et limite** : le coût suit le nombre d'interactions de la période (plage + 90 jours) et le nombre d'inscrits de la plage, pas la taille totale des tables : de l'ordre de la seconde à ce volume (60 000 inscrits et près d'un million d'interactions en deux ans, bien au-delà du volume actuel), dix fois plus à dix fois ce volume. Avec le cache, il est payé au plus une fois par heure, par plage et par instance, mais la première lecture d'une plage attend le calcul. Au-delà de quelques millions d'interactions par période, il faudra garder le résultat des cohortes closes (un mois dont J+90 est observable ne change plus, sauf suppression de données), dans une table alimentée par une tâche planifiée : seules les 4 dernières cohortes seraient alors calculées à la lecture.

## Cache

Port `CacheRetentionCohortesPort`, implémentation `CacheRetentionCohortesMemoire` (infrastructure), sans bibliothèque, sur le modèle de la heatmap (ADR 0004).

| Sujet | Règle |
|---|---|
| Pourquoi | Un calcul lit toutes les interactions de la période : de l'ordre de la seconde au volume mesuré, et proportionnel à l'activité de la plateforme ; les chiffres d'une cohorte bougent au jour près (fenêtres de 30 jours, observabilité à minuit) : servir le même calcul une heure, en le disant (`calculeLe`, `valableJusqua`), ne change rien à leur lecture, rend instantanées les lectures suivantes, et protège la base des rechargements répétés de l'écran. Écarté : aucun cache (chaque ouverture et chaque changement de filtre relancerait la lecture de toute la période) |
| Clé | La plage de mois **résolue** (après valeurs par défaut) : `?jusqua=2026-12` et la requête sans paramètre en décembre 2026 partagent la même entrée |
| Capacité | **16 plages** au plus, la moins récemment lue part la première : les plages possibles sont nombreuses, celles qu'un écran lit sont quelques-unes ; quelques kilo-octets par entrée |
| Expiration | Servie tant que l'horloge injectée est dans [calculeLe, calculeLe + durée de vie[ ; à l'échéance exacte, recalcul ; horloge revenue avant `calculeLe` : recalcul |
| Durée de vie | `kartier.analytics.cohortes.duree-cache` (`KARTIER_COHORTES_DUREE_CACHE`), ISO-8601, une heure par défaut, de 1 s à 24 h, sinon refus de démarrer |
| Concurrence | **Un seul calcul à la fois par instance**, quelle que soit la plage : des administrateurs qui lisent en même temps des plages différentes ne lancent pas plusieurs calculs lourds en parallèle sur la base. Les appelants de la même plage attendent le calcul et reçoivent son résultat. Une entrée valable est servie sans attendre un calcul en cours |
| Erreur | Un calcul en erreur ne remplace rien et remonte à l'appelant ; une rétention expirée n'est jamais resservie |
| Accès | L'administrateur est vérifié en base **avant** le cache, à chaque appel |

Chaque instance a son propre cache : deux instances peuvent servir des calculs d'âges différents (au plus une heure chacun). Un cache partagé remplacerait l'implémentation du port sans toucher au use case.

## Limites et suites proposées

- **Changements de statut d'une demande non comptés** : un prestataire qui accepte et termine des demandes sans devis, sans message, sans note ni litige est compté inactif. Avec le séquestre (#5), une prestation payée passe par un devis, ce qui limite le biais ; il reste réel pour le travail hors paiement. Remède proposé (hors périmètre de #17, à ouvrir) : dater chaque transition sur la demande (`acceptee_le`, `terminee_le`, `annulee_le` et `annulee_par`), chacune n'arrivant qu'une fois, puis l'ajouter à la vue.
- **Paiement** : aucun prestataire de paiement n'est intégré (#4) ; `PAIEMENT` ne produit aucune ligne aujourd'hui, et comptera dès que les encaissements seront enregistrés.
- **KYC** : seule la dernière soumission d'une pièce est datée.
- **Rétroactivité** : ajouter une nature d'interaction recalcule les cohortes passées avec la nouvelle définition ; la migration qui la change le date.
- **Comptes supprimés** : ils disparaissent de leur cohorte (aucun endpoint ne supprime un compte aujourd'hui).
- **Fuseau** : dates en `TIMESTAMP` sans fuseau ; la base et l'application doivent partager le même fuseau (comme pour toutes les dates du schéma).
