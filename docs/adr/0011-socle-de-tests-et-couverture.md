# ADR 0011 : socle de tests, parcours critiques et seuil de couverture

- **Statut** : proposé, 2026-12-26 (#30), à valider par le propriétaire du dépôt (décisions marquées **[à valider]**)
- **Contexte** : l'audit du 2026-12-24 (#30) constatait 0 test et aucune exécution de la CI. Depuis : tests unitaires
  (surefire), tests d'intégration sur PostgreSQL réel (failsafe, Testcontainers, #49), CI sur chaque PR et chaque push sur
  `main`. Il restait deux manques : des étapes du scénario manuel de #3 sans test d'intégration (connexion, notifications,
  statistiques et liste de l'administration, chat de bout en bout en REST et en STOMP), et aucune mesure de ce que la suite
  couvre : une CI verte ne disait rien d'un recul de la couverture.

## Décisions

1. **Deux niveaux de tests, séparés par le nom de la classe.**
   - `*Test` : tests unitaires, `mvn test`, sans Docker ; substituts en mémoire (`application/fake`), horloge réglable.
   - `*IT` : tests d'intégration, `mvn verify` (failsafe), application complète sur PostgreSQL 15 réel
     (`support/AvecPostgresReel` : un conteneur par JVM, migrations Flyway jouées au démarrage, puis
     `ddl-auto: validate`). Tout test qui a besoin de la base, du serveur HTTP ou du broker STOMP est un `*IT`.
   - Une classe de test qui ne suit aucun des motifs de surefire (`*Test`, `*Tests`, `Test*`, `*TestCase`) ni de failsafe
     (`*IT`, `IT*`, `*ITCase`) n'est jouée par personne, sans erreur : il n'y en a aucune (vérifié pour #30).

2. **Parcours critiques couverts en intégration**, par l'API, avec des jetons émis par l'application et la base relue :

   | Parcours | Classes |
   |---|---|
   | Inscription, connexion, rôle ADMIN refusé (#20), administrateur amorcé, seed V7 verrouillé (#23) | `AuthentificationParcoursIT` |
   | Demandes : création, listes (vides comprises), transitions permises et refusées (#21), notifications | `DemandesEtNotificationsParcoursIT`, `AccesParRoleParcoursIT`, `GestionErreursParcoursIT` |
   | Notifications : liste, compteur, « tout lire », isolation entre utilisateurs | `DemandesEtNotificationsParcoursIT` |
   | Chat : conversation, messages, historique, diffusion STOMP, tiers refusé en REST et en STOMP (#22) | `ChatParcoursIT`, `MessagesVocauxParcoursIT` |
   | Évaluations (revue en double aveugle) | `RevueDoubleAveugleParcoursIT` |
   | Administration : statistiques, liste des comptes, bascules | `AdministrationParcoursIT`, `EcrituresUtilisateurParcoursIT`, `GestionErreursParcoursIT` |

3. **Couverture mesurée par JaCoCo sur les deux suites fusionnées**, dans un profil Maven `couverture` que la CI active
   (`mvn clean verify -Pcouverture`). Les tests d'intégration couvrent ce que les tests unitaires ne peuvent pas atteindre
   (requêtes JPQL et natives, adapters, filtres de sécurité) : mesurer les unitaires seuls sous-estimerait la couverture
   réelle et pousserait à écrire des tests unitaires de requêtes SQL. Hors du profil, aucun agent n'est chargé : `mvn test`,
   `mvn verify` et les lots partiels de tests d'intégration (`-Dit.test=…`) restent inchangés ; un lot partiel ne peut pas
   atteindre un seuil calculé sur la suite entière.

4. **Seuil bloquant** **[à valider]** : la CI échoue si la couverture fusionnée descend sous **97 % des lignes** ou
   **91 % des branches** (règle `BUNDLE` de `jacoco:check`, propriétés `couverture.lignes.minimum` et
   `couverture.branches.minimum` du pom).
   - Mesure de départ (suite complète : code de production de `main` 2e83d8a, 2423 tests unitaires, 295 tests
     d'intégration) : **98,24 % des lignes** (5517 / 5616), **92,65 % des branches** (1753 / 1892), 97,93 % des
     instructions. Les unitaires seuls couvrent 89,00 % des lignes et 88,00 % des branches, les tests
     d'intégration seuls 89,92 % et 66,70 % : chaque suite atteint du code que l'autre n'atteint pas.
   - Vérifié : le seuil relevé juste au-dessus de la mesure (0,9825 des lignes, 0,9266 des branches) fait échouer le
     build (« Rule violated for bundle kartier-backend »).
   - Marge d'un point environ sous la mesure, arrondie vers le bas (environ 70 lignes et 30 branches) : une seule mesure
     complète a été faite, la variation d'une exécution à l'autre (tests de concurrence, ordre des classes, base partagée
     par toutes les IT de la CI) n'est pas connue ; la marge l'absorbe, et une petite PR sans test passe encore, alors
     qu'un recul net échoue.
   - Cliquet : remonter le seuil quand la couverture progresse durablement ; ne jamais le baisser sans mettre cet ADR à
     jour. Une PR sous le seuil ajoute des tests, elle ne baisse pas le seuil.

5. **Code généré exclu de la mesure** : `lombok.config` ajoute `@lombok.Generated` (rétention CLASS, absent à
   l'exécution) au code produit par Lombok, que JaCoCo ignore. L'implémentation MapStruct
   (`UserPersistenceMapperImpl`) reste mesurée : son annotation `@Generated` n'existe que dans les sources, et ce code
   s'exécute bel et bien.

6. **Visibilité dans la CI** : le résumé du job affiche lignes, branches et instructions couvertes ; le rapport HTML est
   joint aux résultats de tests en cas d'échec. Un build réussi sans rapport de couverture échoue : sans rapport,
   `jacoco:check` saute la vérification sans erreur.

## Diagnostic : « la CI ne s'exécute pas »

Le workflow `ci.yml` est sur `main` depuis la PR #18 (2026-03-26), avec les déclencheurs `push` et `pull_request` sur
`main`, inchangés depuis. En mars, trois événements auraient dû produire une exécution (ouverture de #18, push de sa
fusion 851bcfe, ouverture de #19) : aucune n'existe, et la cause n'est plus observable aujourd'hui (paramètres du compte à
l'époque, ou exécutions supprimées). Entre mars et le 2026-12-24, aucun push sur `main` ni aucune PR : rien à exécuter.
Depuis la PR #43 (2026-12-24, exécution 51607393719), chaque événement a son exécution. Le 2026-12-26, les exécutions
échouent en quelques secondes, sans démarrer : « recent account payments have failed or your spending limit needs to be
increased » ; c'est la facturation du compte GitHub, pas la configuration du dépôt.

## Conséquences

- Reproduire la CI en local : `mvn clean verify -Pcouverture` (Docker requis) ; rapport dans
  `target/site/jacoco/index.html`.
- Une PR qui ajoute du code non testé peut faire passer la couverture sous le seuil.
- Durée de la CI : 2 min 09 s au dernier run vert sans couverture (5390aa3, dont 32 s d'unitaires et 75 s d'intégration).
  Le surcoût de l'agent JaCoCo se lira au premier run avec le profil : au moment de cette décision, les runs ne démarrent
  pas (facturation du compte). En conteneur sur le poste de développement, compilation, 2423 tests unitaires et 16 tests
  d'intégration sous agent : 178 s.
