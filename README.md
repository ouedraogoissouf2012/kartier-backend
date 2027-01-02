# kartier-backend

API de Kartier, marketplace de services de proximité (Abidjan). Spring Boot 3.2, Java 21, architecture hexagonale,
PostgreSQL avec Flyway.

Confidentiel. Dépôt privé.

## Prérequis

| Outil | Version | Remarque |
|---|---|---|
| JDK | **21** | La référence, celle de la CI, inscrite dans `.java-version`. Un JDK plus récent compile et teste depuis Lombok 1.18.38 et ByteBuddy 1.17.5 (#36) — voir [docs/configuration.md](docs/configuration.md#jdk-de-compilation-36). |
| Maven | 3.9+ | Pas de wrapper dans le dépôt : utiliser un Maven installé. |
| PostgreSQL | 15+ | Une base accessible ; les migrations Flyway sont jouées au démarrage. |
| Docker | pour `mvn verify` seulement | Les tests d'intégration démarrent un PostgreSQL éphémère par Testcontainers. |

## Configuration

**Aucun secret ne vit dans le dépôt** (#23) : tout vient de l'environnement, et l'application **refuse de démarrer**
s'il manque une variable obligatoire, plutôt que de se rabattre sur une valeur de repli. La liste complète, avec les
valeurs par défaut et les durées, est dans **[docs/configuration.md](docs/configuration.md)** ; l'essentiel pour
démarrer :

| Variable | Obligatoire | Rôle |
|---|---|---|
| `SPRING_PROFILES_ACTIVE` | **oui** | `dev` ou `prod`, jamais les deux, jamais aucun (#34). |
| `DB_URL`, `DB_USERNAME` | oui hors `dev` | En `dev`, `jdbc:postgresql://localhost:5432/kartier_db` et `postgres` par défaut. |
| `DB_PASSWORD` | **oui** | Aucune valeur par défaut, aucun profil excepté. |
| `JWT_SECRET` | **oui** | Base64, 256 bits minimum : `openssl rand -base64 48`. |
| `KARTIER_KYC_REPERTOIRE` | **oui** | Chemin absolu, hors d'un dossier servi par un serveur web. |
| `KARTIER_KYC_CLE_CHIFFREMENT` | **oui** | Base64 de **exactement** 256 bits : `openssl rand -base64 32`. La perdre rend illisibles toutes les pièces et tous les messages vocaux déjà stockés : la sauvegarder à part de leurs répertoires. |
| `KARTIER_CORS_ORIGINES` | oui hors `dev` | Origines navigateur, séparées par des virgules. En `dev`, `localhost:4200` et `localhost:3000`. |
| `KARTIER_ADMIN_EMAIL`, `KARTIER_ADMIN_MOT_DE_PASSE` | facultatives, **ensemble** | Amorcent l'administrateur au démarrage ; mot de passe de 12 caractères minimum. À retirer une fois le compte créé. |

## Lancer

```bash
# Profil dev : base locale par défaut, journaux applicatifs en DEBUG, documentation de l'API publiée.
export SPRING_PROFILES_ACTIVE=dev
mvn spring-boot:run

# Ou à partir du jar
mvn -DskipTests package
java -jar target/kartier-backend-0.0.1-SNAPSHOT.jar
```

L'API écoute sur le port **8080** par défaut (`--server.port=…` pour en changer). Les migrations Flyway sont
appliquées au démarrage ; `ddl-auto` vaut `validate`, donc le schéma n'est jamais modifié par Hibernate.

## Documentation de l'API

En profil `dev` seulement : **`/swagger-ui.html`** et `/v3/api-docs`. En `prod`, les deux sont désactivés — le
contrat se lit sur un poste de développement ou en CI (ADR 0015).

Les points d'entrée protégés attendent un jeton JWT. Dans Swagger UI : **Authorize**, puis coller le jeton renvoyé
par `POST /api/v1/auth/login` — sans le préfixe `Bearer`, que Swagger UI ajoute lui-même. Le jeton vaut 24 h et est
révoqué par un changement de rôle, une désactivation ou une réactivation du compte (#29).

## Tests

```bash
mvn test                      # tests unitaires seuls
mvn verify                    # + tests d'intégration (*IT) sur un PostgreSQL réel — Docker requis
mvn verify -Pcouverture       # + rapport JaCoCo et seuils de couverture (ADR 0011), ce que joue la CI
```

Le code généré par Lombok est exclu de la mesure de couverture (`lombok.addLombokGeneratedAnnotation`), qui ne
porte donc que sur le code écrit à la main.

Sur un poste où le JDK par défaut n'est pas le 21, forcer le bon JDK pour Maven (`JAVA_HOME`) : voir
[docs/configuration.md](docs/configuration.md#jdk-de-compilation-36).

## Architecture

Hexagonale, vérifiée par ArchUnit à chaque build : la couche web ne parle qu'à `application` et `domain`, jamais à
`infrastructure`. Les décisions structurantes sont consignées dans **[docs/adr/](docs/adr/)** — profils et origines
navigateur (0015), pagination par curseur (0013), séquestre des fonds (0005), socle de tests et couverture (0011),
politique de mot de passe et limitation des tentatives (0016), badge « Artisan Certifié Kartier » (0017), cascade des
notifications (0018), entre autres.
