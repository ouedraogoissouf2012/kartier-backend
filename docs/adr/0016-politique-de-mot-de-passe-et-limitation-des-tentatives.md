# ADR 0016 : une politique de mot de passe partagée et une limitation des tentatives de connexion

- **Statut** : proposé, 2027-01-02 (#35), à valider par le propriétaire du dépôt (décisions marquées **[à valider]**)
- **Contexte** : lu sur la tête de `main` (`f761d7d`) :
  - `RegisterRequest` exigeait `@Size(min = 6)` et aucune borne haute, alors que `AmorcerAdministrateurService`
    exigeait 12 caractères pour l'administrateur : deux règles pour le même mot de passe, la plus faible étant
    celle qui ouvre les comptes clients ;
  - **aucune** borne haute nulle part, alors que BCrypt ignore silencieusement tout ce qui dépasse 72 octets :
    deux mots de passe partageant leurs 72 premiers octets ouvrent le même compte, et l'utilisateur qui croit
    avoir allongé son secret n'a rien allongé du tout ;
  - aucune limitation de débit sur `/api/v1/auth/login`, donc aucun frein à la force brute ni au bourrage
    d'identifiants ; l'audit du 2026-12-24 le notait sans dépendance dédiée disponible ;
  - un mécanisme de 429 existait déjà pour les positions GPS trop rapprochées
    (`PublicationTropFrequenteException`, #11), avec l'attente restante dans `Retry-After`.

## Décisions

1. **Une seule source de vérité, `PolitiqueMotDePasse` dans le domaine [à valider].** Minimum 12 caractères —
   la valeur que l'amorçage administrateur exigeait déjà, donc aucun nouveau nombre arbitraire — et maximum
   **72 octets UTF-8**. L'inscription et l'amorçage s'y réfèrent tous les deux : un compte client ne peut plus
   être moins bien protégé qu'un compte d'administration, et l'amorçage hérite de la borne haute qui lui
   manquait. Alternative écartée : relever `@Size(min = …)` dans le DTO seulement — la règle serait restée
   écrite à deux endroits, donc vouée à diverger de nouveau.

2. **La borne haute se compte en octets, pas en caractères.** `@Size` compte des caractères et laisserait passer
   40 caractères accentués (80 octets) ou 24 emojis (96 octets), dont la fin ne serait jamais vérifiée. D'où une
   contrainte maison, `@MotDePasseConforme`, adossée à la même politique. Le validateur laisse la valeur absente
   à `@NotBlank`, pour que le client reçoive « le mot de passe est obligatoire » et non un message de longueur.

3. **La politique est vérifiée aussi dans le use case, pas seulement dans le DTO.** Même raison qu'au #20 pour le
   rôle : tout appelant — web, mobile, USSD demain — passe par `RegisterUserService`. La validation du DTO donne
   un 400 lisible ; celle du use case garantit l'invariant quel que soit le point d'entrée.

4. **Limitation par IP *et* par compte, les deux ensemble [à valider].** La seule IP laisserait un botnet viser un
   compte unique ; le seul compte laisserait une machine balayer mille comptes. `LimiteurTentativesConnexion`
   compte les échecs par clé opaque — l'appelant y met l'une ou l'autre — et `GardeTentativesConnexion` entoure la
   connexion, de sorte que le contrôleur ne porte aucune logique.

5. **Seul un échec d'identifiants compte.** Un compte désactivé n'est pas un essai de devinette : le compter
   permettrait de faire bloquer l'IP d'un titulaire légitime en désactivant son compte.

6. **Fenêtre glissante grossière et mémoire bornée.** Chaque clé retient l'instant de son premier échec encore
   valable et un compteur, au lieu d'une liste d'horodatages : moins précis, mais borné. La table est plafonnée
   (`kartier.securite.connexion.capacite`, 50 000 par défaut) et évince d'abord les fenêtres écoulées, puis les
   clés les moins récemment utilisées — sans ce plafond, un attaquant changeant d'adresse à chaque tentative
   ferait grossir la table indéfiniment. Réglages : `max-tentatives` (5), `fenetre` (PT15M).

7. **Réutilisation du contrat de refus existant.** `TropDeTentativesException` suit
   `PublicationTropFrequenteException` : 429, code stable `TROP_DE_TENTATIVES_CONNEXION`, attente restante dans
   `Retry-After` arrondie au-dessus. L'arrondi est factorisé, pas recopié. Le corps ne dit ni quelle clé est
   bloquée, ni si le compte visé existe : sans cela, la limitation deviendrait un oracle d'existence de comptes.

## Conséquences

- Les mots de passe existants de moins de 12 caractères restent **valides à la connexion** : rien n'est vérifié à
  ce moment-là, et couper l'accès aux comptes déjà créés serait une régression de service. Leur mise en
  conformité suppose un parcours de changement de mot de passe, qui n'existe pas encore — **dette déclarée**,
  à traiter le jour où ce parcours arrivera.
- L'état du limiteur vit **en mémoire, par instance**. À une seule instance, c'est exact ; à plusieurs, chaque
  instance compte de son côté et le seuil effectif est multiplié par leur nombre — **dette déclarée**, qui
  rejoint celle du broker STOMP en mémoire (docs/configuration.md) : le jour d'un déploiement multi-instances,
  il faudra un compteur partagé (Redis).
- **Le seuil est franchissable de quelques essais sous rafale**, et c'est assumé : la vérification des identifiants
  se place entre le contrôle et l'enregistrement de l'échec, et ne peut pas être tenue sous verrou. Mesuré à
  l'écriture du test : 8 fils lançant 80 tentatives en obtiennent 6 au lieu de 5. Le dépassement est borné par le
  nombre de requêtes simultanées et ne croît pas avec la durée de l'attaque. Ce qui est strictement garanti, et
  testé : le nombre d'échecs *enregistrés* ne dépasse jamais le seuil, et la clé finit bloquée. Alternative
  écartée : réserver la place dès le contrôle — il faudrait libérer cette réservation même lorsqu'une requête
  meurt en plein milieu, faute de quoi un compte resterait bloqué jusqu'à l'expiration de la fenêtre.
- L'adresse retenue est `getRemoteAddr()`. Derrière un proxy qui ne serait pas configuré pour réécrire l'adresse
  d'origine, toutes les requêtes partageraient la clé du proxy et le seuil bloquerait tout le monde —
  **dette déclarée** : il faudra `server.forward-headers-strategy` et une confiance explicite dans le proxy
  avant de passer derrière un balanceur.
