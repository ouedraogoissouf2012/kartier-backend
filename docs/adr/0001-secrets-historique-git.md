# ADR 0001 : secrets publiés dans l'historique git

- **Statut** : accepté, 2026-12-24 (#23)
- **Contexte** : le commit initial `13c8d10` contient le mot de passe PostgreSQL, une valeur par défaut du secret JWT et le mot de passe de l'administrateur créé par migration. #23 les retire du code, mais ils restent dans l'historique.

## Décision
**On ne réécrit pas l'historique.** On traite ces valeurs comme publiques et on rend leur fuite sans effet :

1. **Rotation** de chaque secret sur chaque environnement (liste dans `docs/configuration.md`).
2. **Refus au démarrage** du secret JWT publié (`CleJwt`), même s'il est fourni explicitement.
3. **Verrouillage** par la migration V12 de tout administrateur qui utilise encore le mot de passe publié.

## Raisons
- **Une réécriture ne retire pas un secret déjà sorti.** Clones locaux, forks, caches et références de pull requests conservées par GitHub gardent les anciens objets. Seule la rotation rend la valeur inutile.
- **Le coût d'une réécriture est réel** : `push --force` sur `main`, clones des trois postes et de la CI à refaire, liens vers les commits cassés dans les issues et PR déjà rédigées (#2, #3, #20 à #22…).
- **Dépôt privé** et développeur unique : l'exposition passée est limitée aux personnes qui ont eu accès au dépôt.

## Conséquences
- Ces valeurs ne doivent plus jamais servir : la rotation est **obligatoire** et non optionnelle.
- Si le dépôt devait devenir public, la question sera réexaminée. Une réécriture n'aurait alors de sens qu'en complément de la rotation, jamais à sa place.
- Garde-fous en place : aucune valeur par défaut pour les secrets dans `application.yml` ; démarrage refusé sans `JWT_SECRET` sûr ni `DB_PASSWORD`.
