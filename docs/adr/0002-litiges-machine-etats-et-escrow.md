# ADR 0002 : litiges, machine d'états et point d'appui de l'escrow

- **Statut** : accepté, 2026-12-25 (#9)
- **Contexte** : #9 demande une résolution des litiges en trois étapes (signalement, médiation, arbitrage), une table `disputes` aux statuts OPEN / MEDIATION / ARBITRATION / RESOLVED / CLOSED, et que l'escrow soit bloqué tant qu'un litige est OPEN ou MEDIATION. L'escrow (#5) n'existe pas encore : il attend le paiement (#4).

## Machine d'états

Le délai court depuis l'entrée dans le statut de départ. L'auteur est le participant (client ou prestataire) qui a ouvert le litige ; la partie mise en cause est l'autre participant.

| Départ | Cible | Auteur | Partie mise en cause | Administrateur |
|---|---|---|---|---|
| (aucun) | OPEN | demande EN_COURS, ou TERMINEE depuis moins de 7 jours | idem | non |
| OPEN | MEDIATION | après 48 h | immédiatement | non |
| OPEN | CLOSED | immédiatement (retrait) | non | non |
| MEDIATION | ARBITRATION | après 72 h | après 72 h | non |
| MEDIATION | RESOLVED | non | non | immédiatement (accord constaté) |
| ARBITRATION | RESOLVED | non | non | immédiatement (décision) |
| RESOLVED, CLOSED | tout | non | non | non |

Source unique : `StatutLitige` (domaine), testée sur les 75 triplets (départ, cible, acteur).

## Décisions

1. **Aucune décision sans médiation**, et **aucun retrait unilatéral une fois Kartier saisi**. La médiation garantit que la partie mise en cause a été entendue avant toute décision ; le retrait en médiation ou en arbitrage priverait l'autre partie d'une décision qu'elle peut vouloir (sinon : ouvrir un litige pour occuper la demande, puis le retirer une fois le délai de signalement écoulé).
2. **Un litige non retiré au plus par demande** (index unique partiel et contrôle du domaine sous verrou de la demande), **plus aucun après une décision**, **retrait définitif pour son auteur** (contrainte `UNIQUE (demande_id, auteur_id)`) : pas de cycle ouvrir / retirer qui bloquerait les fonds à volonté. L'autre partie garde le droit d'ouvrir le sien.
3. **Délai de signalement de 7 jours** après la clôture d'une demande terminée, compté depuis sa dernière mise à jour (`updated_at`), fiable puisque TERMINEE est définitif : même référence que la revue en double aveugle (#7). L'historique des transitions (#56) donnera une date de clôture explicite.
4. **Décision** : bénéficiaire (CLIENT, PRESTATAIRE, PARTAGE), part du prestataire en pourcentage entier (0, 100, ou 1 à 99 pour un partage), motivation de 20 à 2000 caractères, administrateur vérifié en base. `DecisionLitige.repartir` arrondit la part du prestataire au franc inférieur, le reste au client : la somme est exacte.
5. **Fonds bloqués aussi en ARBITRATION**, plus strict que l'issue (OPEN, MEDIATION) : libérer pendant l'arbitrage rendrait la décision inexécutable.
6. **Trust Score, métrique LITIGES** branchée : `1 − pertes / prestations`. Une prestation compte si un litige y est tranché, ou si la demande est terminée depuis au moins 7 jours sans litige en cours ni tranché ; chaque litige tranché coûte la part perdue par le prestataire (`100 − part` centièmes). Un litige seulement ouvert, ou retiré, ne coûte rien : un concurrent ne peut pas dégrader un score en multipliant les signalements.

## Contrat pour l'escrow (#5)

Point d'appui : `SituationLitigieuse.de(demande, litiges)` (domaine), alimenté par `LoadLitigePort.findByDemandeId`. Ce n'est pas un use case : un use case de #5 ne peut pas en appeler un autre (règle ArchUnit).

Dans la transaction qui libère ou rembourse :
1. verrouiller la demande (`LockDemandePort.chargerEtVerrouiller`) : l'ouverture d'un litige prend le même verrou, aucun litige ne peut s'ouvrir entre la lecture et le mouvement de fonds ;
2. construire la situation et faire un `switch` exhaustif sur `etat()` :
   - `BLOQUE` : ni libération ni remboursement ;
   - `DECISION_A_APPLIQUER` : appliquer `decision().repartir(montant séquestré)`, jamais la libération ordinaire ;
   - `LIBRE` : règles ordinaires de l'escrow, mais pas de libération automatique avant `finDuDelaiDeSignalement()`, sinon un litige ouvert ensuite n'aurait plus rien à bloquer ;
3. ne pas changer le statut du litige : l'état des fonds appartient à #5.

## Conséquences

- Les échanges de la médiation passent par la messagerie existante entre les parties et par le médiateur, hors API : pas de messagerie dédiée aux litiges ni de pièces jointes (photos), à ouvrir si le besoin se confirme.
- Aucune tâche planifiée : un litige ne s'escalade pas seul. Une partie dont l'interlocuteur ne répond pas escalade elle-même (la partie mise en cause à tout moment, l'auteur après 48 h).
- Les délais (7 jours, 48 h, 72 h) sont des constantes du domaine, pas des contraintes de la base : les changer ne demande pas de migration.
