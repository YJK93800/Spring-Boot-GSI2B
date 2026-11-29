# AssurCY2000 — version Spring Boot

Application web de gestion d'assurance (clients, contrats, garanties, sinistres, paiements, assistant IA,
statistiques), refaite en **Spring Boot** à partir de la version JEE (servlets + Hibernate).

## Lancer le projet

### Prérequis

- Docker (avec Docker Compose)
- JDK 21
- IntelliJ (ou un terminal : le projet contient Maven Wrapper, `./mvnw`)

Pas de Tomcat à installer : Spring Boot démarre son propre Tomcat.

1. **Configurer les mots de passe** (une seule fois) :
   ```bash
   cp .env.example .env
   ```
   Choisir les mots de passe dans `.env`. Ce fichier est lu à la fois par Docker Compose et par Spring Boot
   (`spring.config.import` dans `application.properties`). Il est ignoré par Git : ne jamais le commiter.

2. **Démarrer la base** :
   ```bash
   docker compose up -d
   docker compose ps      # attendre que mysql soit "healthy"
   ```
   Une seule base peut utiliser le port 3307 à la fois. Si celle du projet JEE est déjà démarrée, deux choix :
   continuer à l'utiliser (sauter cette étape : Spring Boot s'y connecte de la même façon), ou l'arrêter
   (`docker compose down` dans le dossier JEE) avant de démarrer celle-ci, qui part d'une base vide.

3. **Lancer l'application** :
   ```bash
   ./mvnw spring-boot:run
   ```
   ou, dans IntelliJ, lancer la classe `AssurCy2000Application`.
   Au démarrage, Flyway crée ou met à jour les tables (`src/main/resources/db/migration`).

4. Ouvrir http://localhost:8080/AssurCY2000

   Comptes de démo : `client@assurance.local`, `agent@assurance.local`, `admin@assurance.local`,
   mot de passe `Assurance2026!`.

5. **Configurer l'assistant IA** (facultatif, une seule fois) : créer une clé Gemini sur
   https://aistudio.google.com/apikey, puis l'ajouter dans `.env` :
   ```properties
   GEMINI_API_KEY=VOTRE_CLE
   ```
   Redémarrer l'application. Sans clé, le reste du site fonctionne et l'assistant affiche
   « L'assistant n'est pas encore disponible. ».

### Construire le .war

```bash
./mvnw package            # lance aussi les tests : la base doit être démarrée
./mvnw package -DskipTests
```

### Outils

- phpMyAdmin (pour voir la base de données) : http://localhost:8081
  — se connecter avec `DB_USER` / `DB_PASSWORD` du `.env`

## Base de données

- MySQL 8 tourne dans Docker, exposé sur le port **3307** de la machine
  (pour ne pas gêner un MySQL déjà installé).
- Les données sont gardées entre deux `docker compose down` / `up` (volume `mysql-data`).
- Repartir d'une base vide : `docker compose down -v && docker compose up -d`.

## Organisation du code

| Paquet (`com.assurcy2000`) | Rôle |
|---|---|
| `model` | entités JPA (identiques à la version JEE) |
| `repository` | accès aux données : Spring Data JPA, et `StatsJdbcRepository` en JDBC (`JdbcTemplate`) |
| `service` | règles métier et transactions (`@Transactional`) |
| `controller` | contrôleurs Spring MVC (un par page ou groupe de pages) |
| `security` | Spring Security : connexion, rôles (`AccessRules`), CSRF, droits (`Policy`) |
| `scheduling` | tâche horaire : échéances en retard, contrats expirés |
| `ai` | client de l'API Gemini |
| `config` | réglages du Tomcat embarqué (encodage UTF-8 des JSP) |
| `util`, `dto` | validation des saisies, objets échangés avec les vues |

Les vues sont les JSP de `src/main/webapp/WEB-INF/views`.

## Documentation

- `docs/conception` : MCD, diagramme de classes, règles de gestion et correspondance JEE → Spring Boot
- `docs/checklist.md` : suivi de la migration et tests à faire
