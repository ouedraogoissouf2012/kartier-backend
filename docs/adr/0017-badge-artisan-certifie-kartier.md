# ADR 0017 : le badge « Artisan Certifié Kartier » et son workflow de validation

- **Statut** : proposé, 2027-01-02 (#38), à valider par le propriétaire du dépôt (décisions marquées **[à valider]**)
- **Contexte** : lu sur la tête de `main` (`e1fb36a`) :
  - l'issue #38 demande un badge attribué « après un workflow de validation admin », avec quatre critères
    d'acceptation : des critères de certification définis (« KYC validé, ancienneté, note… »), les états
    demandé → en revue → certifié / refusé avec motif, un historique des décisions admin, et le badge exposé dans
    le profil prestataire ;
  - la base existante qu'elle cite est la colonne `users.verifie` (V10) et l'endpoint
    `PUT /api/v1/admin/users/{id}/toggle-verifie` : un **interrupteur**, sans demande, sans critère, sans trace et
    sans motif. `ComputeTrustScoreService` le lit pour la métrique VERIFICATION (#6) ;
  - `DeciderKycService` annonçait déjà la jonction : « la décision ne modifie pas le compte : le statut *vérifié*
    (Trust Score) reste piloté à part **jusqu'à #38** » ;
  - ses deux prérequis sont satisfaits : #8 (KYC, `kyc_dossiers` V15) et #26 (le statut vérifié n'est plus
    réinitialisé par une mise à jour de profil) sont fermées ;
  - la spec citée en source par l'issue (`docs/superpowers/specs/2026-03-26-…`) **n'est pas dans le dépôt** : les
    décisions ci-dessous sont prises à partir du seul énoncé de l'issue, et c'est pourquoi elles sont explicitées.

## Décisions

1. **Cinq états, dont un qui n'est jamais enregistré.** `StatutCertification` : `NON_DEMANDEE`, `DEMANDEE`,
   `EN_REVUE`, `CERTIFIEE`, `REFUSEE`. `NON_DEMANDEE` est l'absence de ligne en base, comme `NOT_SUBMITTED` pour le
   KYC (V15) : un prestataire qui n'a jamais demandé le badge ne coûte aucune ligne, et aucun état « par défaut » ne
   se confond avec un état décidé. La revue **n'est pas un passage obligé** : un dossier manifeste se tranche
   directement depuis `DEMANDEE`, ce que l'issue n'interdit pas et qu'une file d'examen réelle exige.

2. **Quatre critères, tranchés ici et nulle part ailleurs [à valider].** L'issue en nomme trois et laisse la liste
   ouverte (« … ») ; `CritereCertification` fixe les seuils :
   - `KYC_VALIDE` : dossier d'identité `APPROVED` (#8) — un dossier en cours d'examen ou refusé ne vaut pas
     validation ;
   - `ANCIENNETE` : compte créé depuis **90 jours** au moins ;
   - `EVALUATIONS` : **10** évaluations reçues et révélées (#7) au moins ;
   - `NOTE_MOYENNE` : moyenne d'au moins **4** sur 5.

   Les seuils sont des constantes de l'énumération, et chaque libellé les cite : un seuil modifié ne laisse pas un
   texte périmé dans l'API ni dans l'interface. `CritereCertificationTest` le vérifie plutôt que de s'en remettre à
   une relecture. Les valeurs elles-mêmes sont des choix de produit, à confirmer : 90 jours et 10 évaluations sont
   les seuils à partir desquels une moyenne cesse d'être du bruit, sans être hors d'atteinte pour un artisan actif.

3. **Les critères conditionnent la demande, pas la décision.** Ils sont contrôlés au dépôt, jamais à l'examen.
   Trois raisons : l'administrateur tranche sur le dossier qu'il a sous les yeux ; une note qui baisse entre le dépôt
   et l'examen ne doit pas retirer au prestataire une demande déjà déposée ; et la file d'examen ne contient ainsi
   que des dossiers plausibles. Conséquence assumée : remplir les critères **ne donne aucun droit** au badge.

4. **La moyenne se compare en entiers, pas en flottants.** `somme / nombre >= seuil` s'écrit
   `somme >= nombre × seuil`. Avec un `double`, une moyenne de 4,0 pile peut se présenter comme
   3,9999999999999996 et fermer la demande d'un prestataire qui remplit le critère ; `EligibiliteTest` prend
   l'égalité exacte comme cas limite. Sans aucune évaluation, le critère de note n'est **pas** réputé acquis :
   une moyenne qui n'existe pas ne vaut pas une bonne moyenne.

5. **Un délai de 30 jours avant une nouvelle demande, après un refus [à valider].** L'issue prévoit le refus motivé
   mais ne dit rien de la suite. Sans délai, un prestataire refusé redépose aussitôt et occupe indéfiniment la file
   d'examen : le refus n'aurait aucun effet. Le délai est dans le domaine
   (`Certification.DELAI_NOUVELLE_DEMANDE`), et la date à partir de laquelle redemander est rendue au prestataire
   (`prochaineDemandePossibleLe`) plutôt que seulement refusée : il sait quand revenir. Alternative écartée : un
   `Retry-After` en 429, comme pour les positions GPS trop fréquentes (#11) — une attente de 30 jours n'est pas une
   limitation de débit, et un client qui réessaierait après l'attente indiquée ferait n'importe quoi.

6. **Deux tables : l'état courant et l'historique en ajout seul.** `certifications` porte une ligne par
   prestataire ; `certification_historique` une ligne par action survenue. L'historique **ne se reconstitue pas**
   depuis l'état courant : une nouvelle demande après un refus efface la décision précédente de la ligne courante.
   Il porte aussi les demandes du prestataire, et pas seulement les décisions de l'administration : sans elles, deux
   refus successifs se liraient comme deux décisions sur un même dossier, alors qu'une demande les sépare.

7. **L'historique est une projection de l'état, pas un second modèle.** `Certification.evenementCourant()` dérive la
   ligne d'historique de l'état atteint : l'auteur, la date et le motif sont ceux que porte déjà le dossier. Il n'y a
   donc aucun moyen de journaliser une décision qui n'a pas eu lieu, ni d'oublier d'en journaliser une. L'adapter
   n'écrit cette ligne qu'**après** l'écriture conditionnelle : une transition refusée pour conflit n'en laisse
   aucune (`CertificationPersistenceAdapterIT` le vérifie sur PostgreSQL réel).

8. **Une seule route de décision, parce que les trois actions partagent les mêmes contrôles.**
   `PUT /api/v1/admin/users/{id}/certification` porte l'action dans son corps (`EN_REVUE`, `CERTIFIEE`, `REFUSEE`),
   comme `PUT …/kyc-status` pour le KYC. Le domaine arbitre ce qui est possible
   (`Certification.appliquerDecisionAdmin`) : la couche web n'a rien à décider, et un type dédié
   (`ActionCertification`) tient `NON_DEMANDEE` et `DEMANDEE` hors du JSON accepté comme de l'OpenAPI.

9. **L'écriture est conditionnée sur le statut *et* la date de demande.** Comme le KYC l'est sur le statut et la clé
   du document : après un aller-retour `DEMANDEE → REFUSEE → DEMANDEE`, une décision prise sur la première demande
   retrouverait le statut `DEMANDEE` et s'appliquerait à la seconde si la date n'entrait pas dans la condition.

10. **L'attribution du badge marque le compte « vérifié » [à valider].** `users.verifie` reste la source de la
    métrique VERIFICATION du Trust Score (#6) ; le badge en devient la **procédure**, ce que la note de
    `DeciderKycService` annonçait. `User.marquerVerifie()` est idempotent, à la différence de
    `basculerVerification()` : rejouer une attribution ne doit pas dé-vérifier le compte au moment même où le badge
    est attribué. Le lien est à sens unique — un refus ne retire rien — et le **profil public lit le badge sur le
    dossier de certification, jamais sur `users.verifie`** : cette colonne reste basculable à la main par un
    administrateur, donc elle ne prouve pas qu'une demande a été examinée.

11. **Le badge est exposé dans le profil prestataire** (`GET /api/v1/users/{id}/profile`, champ `certifie`), ce que
    demande le quatrième critère de l'issue ; les clients web (#7 du frontend) et mobile (#10) s'y adossent. Le
    dossier complet, lui, reste réservé à son prestataire (`GET /api/v1/prestataires/certification`, avec le détail
    des critères) et à l'administration (`GET /api/v1/admin/users/{id}/certification`, avec l'historique).

## Conséquences

- **`CERTIFIEE` est terminal : le retrait d'un badge n'existe pas.** Un artisan certifié qui se comporterait mal
  garde son badge. C'est hors du périmètre de #38 — dont les états finaux sont « certifié / refusé » — mais c'est
  une **dette déclarée** : le retrait mérite sa propre issue, avec son motif, sa notification et sa trace. En
  attendant, un administrateur peut toujours désactiver le compte (#29), ce qui révoque ses sessions.
- **`toggle-verifie` coexiste avec le badge.** L'interrupteur d'administration subsiste et peut encore
  dé-vérifier un compte certifié : le badge resterait affiché (il se lit sur le dossier) mais la métrique
  VERIFICATION du Trust Score tomberait. Cette incohérence possible est l'objet de l'issue **#93**
  (`toggle-actif` / `toggle-verifie` non idempotents) ; elle n'est pas aggravée ici, puisque le profil ne lit plus
  `users.verifie` pour le badge.
- **L'historique n'est pas paginé.** Un dossier accumule au plus quelques actions par demande, et l'administrateur
  les lit toutes d'un coup pour décider. Si un dossier devait un jour en porter des centaines, c'est le délai entre
  deux demandes (décision 5) qu'il faudrait revoir avant la pagination.
- **Le profil public coûte une lecture de plus** : une recherche par clé primaire sur `certifications`, à chaque
  lecture de profil. Mesurée négligeable au regard des quatre requêtes déjà nécessaires (services, évaluations,
  moyenne, compte) ; la recherche classée (#13), qui lit par lot, n'expose pas le badge et n'est donc pas touchée.
- **L'éligibilité n'est jamais stockée** : elle se recalcule à chaque lecture, depuis trois sources déjà indexées.
  Elle ne peut donc pas périmer, au prix de trois requêtes par consultation du badge par son prestataire.
