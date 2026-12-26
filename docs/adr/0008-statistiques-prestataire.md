# ADR 0008 : statistiques d'activité du prestataire

- **Statut** : proposé, 2026-12-26 (#27), à valider par le propriétaire du dépôt (décisions marquées **[à valider]**)
- **Contexte** : `GET /api/v1/users/me/stats` répondait **500 à chaque appel**. Le contrôleur lisait le repository JPA et
  appelait `countByPrestataireIdAndStatut(UUID, String)` avec `"ACCEPTEE"` et `"REFUSEE"`, statuts qui n'existent pas
  (`StatutDemande` : `OUVERTE`, `EN_COURS`, `TERMINEE`, `ANNULEE`) : Hibernate refuse un `String` pour un attribut énuméré
  (`InvalidDataAccessApiUsageException`), et le gestionnaire générique répondait 500. Même sans cette exception, le calcul
  était faux : le taux d'acceptation comptait les demandes encore en attente comme non acceptées. Le frontend (PR #33)
  affiche « Statistiques indisponibles » et attendait des « revenus » que l'API n'a jamais fournis ; le mobile (PR #44) lit
  les cinq champs de l'ancien contrat.

## Définitions

Toutes les valeurs portent sur **un seul ensemble** : les demandes **adressées** au prestataire (`prestataire_id`) et
**reçues pendant la période** (`created_at`), chacune dans son **statut au moment du calcul**. N'en font jamais partie :
les demandes d'un autre prestataire, celles adressées à personne, celles où il est client.

`created_at` est la seule date fiable d'une demande : `updated_at` est écrasé à chaque transition et l'auteur d'une
transition n'est pas conservé (#56). « Terminées pendant les 30 derniers jours » n'est donc pas mesurable : on mesure
« reçues pendant les 30 derniers jours, terminées aujourd'hui ».

Les définitions reposent sur la machine d'états (#21) : seul le prestataire fait passer une demande `OUVERTE` à
`EN_COURS` ; `TERMINEE` ne suit que `EN_COURS` ; `ANNULEE` ne suit que `OUVERTE`, par le prestataire (refus) ou le client
(retrait). Un test garde-fou (`StatistiquesPrestataireTest`) échoue si cette machine change.

| Champ | Définition |
|---|---|
| `periode`, `debut`, `fin` | `tout` (défaut), `7j`, `30j` ou `90j` ; fenêtre [`debut`, `fin`], bornes incluses ; `fin` = instant du calcul (horloge injectée, heure locale, à la microseconde) ; `debut` = `fin` − 7, 30 ou 90 jours de 24 h, `null` pour `tout` |
| `totalDemandes` | toutes les demandes de l'ensemble ; = en attente + en cours + terminées + annulées |
| `demandesEnAttente` | `OUVERTE` : sans réponse du prestataire |
| `demandesEnCours` | `EN_COURS` |
| `demandesTerminees` | `TERMINEE` |
| `demandesAnnulees` | `ANNULEE` : refus du prestataire **ou** retrait du client avant acceptation, indiscernables (#56) |
| `demandesAcceptees` | en cours + terminées : toutes celles que le prestataire a acceptées |
| `tauxAcceptation` | `100 × acceptées / (acceptées + annulées)`, entier **arrondi vers le bas** ; `null` si le dénominateur est nul |
| `montantDevisAcceptesXof` | somme des devis au statut `ACCEPTE` de ces demandes, **sauf celles qui ont été annulées** |

## Décisions

1. **Un use case, une requête d'agrégation.** `GetStatistiquesPrestataireUseCase` → `LoadDemandesRecuesParStatutPort` →
   une requête JPQL typée sur les énumérations du domaine (`GROUP BY statut`, jointure externe sur le devis accepté), sans
   charger aucune demande. Une demande a au plus un devis accepté (`ux_devis_actif_par_demande`, V13) : la jointure ne la
   compte qu'une fois. La requête ne fait qu'agréger ; écarter le montant des annulées est une règle du domaine
   (`StatistiquesPrestataire`). Les méthodes `countByPrestataireId` et `countByPrestataireIdAndStatut(UUID, String)` sont
   supprimées, et l'exception ArchUnit « dette #27 » de `HexagonalArchitectureTest` avec elles : plus aucun contrôleur ne
   touche JPA. Sans début (`tout`), la borne s'écrit `created_at >= COALESCE(:debut, created_at)` : pgjdbc envoie les
   dates sans type et PostgreSQL refuse `:debut IS NULL` (« could not determine data type of parameter », mesuré en IT).
   Plan mesuré (e2e, requête préparée, 48 000 demandes de 400 prestataires, 24 000 devis acceptés) : demandes lues par
   `idx_demandes_prestataire` (120 lignes) dans les deux cas ; devis lus par `ux_devis_actif_par_demande` pour `tout`
   (447 pages, 1,5 à 3,6 ms), mais par un parcours complet de `devis` pour `30j` (370 pages sur 375, 5,9 à 9,9 ms) : à ce
   volume, le planificateur juge la table entière moins chère que 120 accès par index. À dix fois ce volume (480 000
   demandes, 240 000 devis), plus aucun parcours séquentiel : `30j` 471 pages (0,8 ms), `tout` 452 pages (1,6 ms). Le coût
   suit le nombre de demandes du prestataire, pas la taille des tables : aucun index ajouté.
2. **[à valider] Période : tout l'historique par défaut, fenêtres glissantes de 7, 30, 90 jours.** Même ensemble fermé que
   la heatmap (ADR 0004). Le défaut `tout` garde le sens historique de l'endpoint (le web l'affiche comme « Demandes que vos
   clients vous ont adressées sur Kartier »). Code inconnu : 400 avec les valeurs acceptées, sans la valeur reçue ;
   `?periode=` vide : le défaut.
3. **[à valider] Taux d'acceptation : les demandes en attente n'y entrent pas, toutes les annulées y entrent.** Une
   demande en attente n'a pas encore de réponse : la compter comme refusée (calcul d'origine) punissait un prestataire
   pour ses demandes du jour. Les retraits du client comptent comme des refus tant que #56 ne conserve pas l'auteur d'une
   transition : le taux est une **borne basse** du taux de réponses positives. Quand #56 sera livrée, le dénominateur
   deviendra « acceptées + refusées par le prestataire » et `demandesRefusees` pourra revenir avec un sens juste.
4. **[à valider] Arrondi vers le bas, entier.** Le contrat d'origine est un entier, et le mobile lit
   `tauxAcceptation as int?` : un décimal (convention des autres taux du dépôt, au dixième) ferait échouer sa lecture.
   Vers le bas : le taux affiché ne dépasse jamais le taux exact, 100 % seulement sans aucune annulation (199 acceptées
   sur 200 : 99 %, pas 100 %).
5. **Pas de taux sans demande ayant une issue : `null`, jamais 0 %.** Un nouveau prestataire n'a pas refusé 100 % de ses
   demandes.
6. **[à valider] Montant : les devis acceptés, nommés comme tels ; aucun « revenu ».** Aucun argent ne transite par
   Kartier tant que le prestataire de paiement (#4) n'existe pas : aucun séquestre ne peut être encaissé, donc aucun ne
   peut être libéré (ADR 0005). Un « montant libéré » vaudrait 0 partout ; un « revenu » serait inventé. Le seul montant
   qui fasse foi est celui du devis accepté (#49) : c'est ce que les clients ont accepté de payer. Il est exposé sous le
   nom `montantDevisAcceptesXof`, hors demandes annulées (une demande annulée après l'accord sur le prix ne sera jamais
   réalisée, son séquestre est annulé ou remboursé). Il compte encore une prestation remboursée par la décision d'un
   litige : ce n'est **pas** un revenu, et la description OpenAPI le dit. Quand #4 sera livrée, un montant
   « libéré au prestataire » (part prestataire des séquestres réglés) pourra s'y ajouter. Alternative écartée : ne rien
   exposer (le web attendait un montant ; celui-ci est exact et nommé honnêtement). Le retirer reste possible sans
   casser un client : aucun ne le lit encore.
7. **Accès : rôle du jeton seulement (ADR 0007, règle 4).** `@PreAuthorize("hasRole('PRESTATAIRE')")` : un client ou un
   administrateur reçoit 403 « Accès refusé », avant tout examen de la période. Le use case ne relit pas le compte : il ne
   lit que les demandes adressées à l'appelant et ne peut rien révéler d'autrui, comme les listes de l'appelant. La
   révocation des comptes désactivés sur toutes les lectures reste l'objet de #29.

## Changement de contrat

| Champ | Avant (jamais servi : 500) | Après |
|---|---|---|
| `totalDemandes` | toutes les demandes | demandes reçues dans la période (`tout` par défaut : inchangé) |
| `demandesAcceptees` | statut « ACCEPTEE » (inexistant) | en cours + terminées |
| `demandesTerminees` | `TERMINEE` | inchangé (dans la période) |
| `demandesRefusees` | statut « REFUSEE » (inexistant) | **retiré** ; voir `demandesAnnulees` |
| `tauxAcceptation` | `int`, 0 sans demande | `Integer`, `null` sans demande ayant une issue |
| `periode`, `debut`, `fin`, `demandesEnAttente`, `demandesEnCours`, `demandesAnnulees`, `montantDevisAcceptesXof` | — | **ajoutés** |

- **Web** (`kartier-frontend`) : lit `totalDemandes` et `demandesTerminees` seulement, sans paramètre : aucune adaptation
  nécessaire, la page profil affichera enfin ces deux compteurs (même sens : tout l'historique) au lieu de « Statistiques
  indisponibles » ; l'interface `StatistiquesApi` déclare encore `demandesRefusees` (type seulement, jamais lu).
- **Mobile** (`kartier-mobile`) : lit les cinq anciens champs avec `?? 0`. Sans mise à jour, la tuile « Refusées »
  affichera **0** en permanence, et « Taux d'acceptation » **0 %** pour un prestataire sans demande tranchée (au lieu
  d'une absence). « Acceptées » comprend désormais les terminées. À adapter : tuile « Annulées », taux absent, éventuellement
  « En attente ».

## Conséquences

- La page profil du web affiche enfin ses statistiques ; le mobile doit suivre (voir ci-dessus).
- #56 (historique des transitions) permettra de distinguer refus et retrait, de dater acceptation et clôture, et donc de
  proposer « terminées pendant la période » ; les définitions de cet ADR seront à revoir avec elle.
- #4 (prestataire de paiement) permettra d'exposer un montant réellement libéré au prestataire.
