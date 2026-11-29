# Migration Spring Boot — Checklist

Mise à jour le 29/11/2026. Cochez les cases dans vos commits au fur et à mesure.

Comptes de démo (données V3) : `client@`, `agent@`, `admin@assurance.local` / `Assurance2026!`.

## Règles de conversion (rappel)

| Version JEE | Version Spring Boot | Exemple déjà fait |
|---|---|---|
| `XxxDao extends BaseDao` | `XxxRepository extends JpaRepository` + `@Query` pour les `join fetch` | `UserRepository`, `ClaimRepository` |
| `new XxxDao()`, `new XxxService()` | injection par le constructeur (`@Service`, `@Controller`) | `ClaimService` |
| `tx.inTransaction(() -> ...)` | `@Transactional` (ou `@Transactional(readOnly = true)` pour une lecture) | `ClaimService` |
| `@WebServlet` + `doGet` / `doPost` | `@Controller` + `@GetMapping` / `@PostMapping` (choix par `params = ...`) | `ClientClaimController` |
| `user(req)` | `@AuthenticationPrincipal SessionUser me` | tous les contrôleurs |
| `req.setAttribute(...)` + `render(...)` | `model.addAttribute(...)` + `return Views.XXX` | `RegisterController` |
| `redirect(req, resp, "/x")` | `return "redirect:/x"` | `RegisterController` |
| `rejectForm(req, resp, errors)` | `model.addAttribute(FormView.ERRORS, errors)` + `response.setStatus(400)` | `ClientClaimController.reject` |
| `idParam(req, "id")` | `@RequestParam("id") String id` + `Ids.required(id)` (404 si invalide) | `AgentClaimController` |
| `RequestParams.optionalEnum(...)` | `Ids.optionalEnum(...)` | `AgentClaimController` |
| `Part` (multipart) | `MultipartFile`, converti en `UploadedFile` | `ClientClaimController.files` |
| `UserSession.success(req, ...)` | inchangé (ajouter `HttpServletRequest request` en paramètre) | `RegisterController` |
| `AppConfig.xxx()` | propriété dans `application.properties` + `@Value("${...}")` | `AttachmentStorage` |
| Listener avec `ScheduledExecutorService` | méthode `@Scheduled` (+ `@EnableScheduling`) | — |

Les JSP ne changent pas : garder les mêmes noms d'attributs et les mêmes URL.

## Déjà converti

### Base du projet
- [x] Squelette Spring Boot (war, JSP, MySQL, Flyway, `.env` lu par `spring.config.import`)
- [x] Classe principale dans `com.assurcy2000`
- [x] Modèle, enums, DTO, `Validation`, exceptions, migrations SQL, webapp copiés
- [x] Encodage UTF-8 des JSP et `.jspf` (`JspConfig`, remplace le `jsp-config` du `web.xml`)
- [x] Pages d'erreur 403 / 404 / 500 (`GlobalExceptionHandler`, `views/error.jsp`)
- [ ] Vérifier que `./mvnw spring-boot:run` démarre (Flyway OK, Hibernate `validate` OK)

### Authentification et rôles (2.1)
- [x] Connexion / déconnexion avec Spring Security (`SecurityConfig`, `AppAuthenticationProvider` → `AuthService.login`)
- [x] Inscription (`RegisterController`)
- [x] Règles d'accès par rôle (`AccessRules`, ex-`RoleFilter`) et CSRF (`csrf.jspf`, jeton `_csrf`)
- [x] Page demandée avant la connexion retrouvée après (`LoginSuccessHandler`)
- [x] `UserRepository`, `RoleRepository`
- [ ] Tester : mauvais mot de passe (message + email conservé), compte désactivé, inscription (champ vide, moins de 18 ans, email pris, inscription valide)
- [ ] Tester : client sur `/admin/users` → 403 ; déconnexion → « Vous avez été déconnecté. » (accents corrects)

### Sinistres (2.5)
- [x] `ClaimRepository`, `ClaimAttachmentRepository`, `ClaimCommentRepository`, `ClaimHistoryRepository`
- [x] `ClaimService` (suppression des fichiers copiés si la transaction est annulée)
- [x] `ClientClaimController` (`/client/claims`) et `AgentClaimController` (`/agent/claims`, `/admin/claims`)
- [ ] Tester côté client : déclaration avec pièce jointe, erreur de saisie (formulaire réaffiché), ajout de pièces, ouverture d'une pièce
- [ ] Tester côté agent : DECLARE → EN_ANALYSE → ACCEPTE → INDEMNISE, refus, commentaire, recherche et onglets
- [ ] Tester côté admin : lecture seule sur `/admin/claims`

## À convertir

### Tableau de bord et historique du client (2.1)
- [x] `ClientDashboardService` → `@Service` (page d'arrivée du client après la connexion)
- [x] `ClientDashboardServlet` (`/client/dashboard`) → `ClientDashboardController`
- [ ] Tester : compteurs (contrats, actifs, en attente, primes, sinistres en cours), contrats récents avec garanties, dernier sinistre, prochaine échéance, derniers paiements
- [x] `HistoryService` → `@Service`
- [x] `ClientHistoryServlet` (`/client/history`) → `ClientHistoryController`
- [ ] Tester : sinistres et contrats dans l'ordre, du plus récent au plus ancien, liens vers le détail, conversation avec l'assistant (messages déjà enregistrés avec la version JEE)

### Profil (2.1)
- [x] `UserService` → `@Service` (utilise `UserRepository`)
- [x] `ProfileServlet` (`/profile`) → `ProfileController` (`UserSession.refresh(...)` après une modification)
- [ ] Tester : modifier téléphone et adresse, email déjà pris, changer le mot de passe (mauvais puis bon mot de passe actuel)

### Utilisateurs côté agent et admin (2.1)
- [x] `AdminUsersServlet` (`/admin/users`) et `AdminUserEditServlet` (`/admin/users/edit`) → `AdminUserController`
- [ ] Tester en admin : désactiver un compte (puis essayer de s'y connecter), changer un rôle, corriger un nom, essayer sur son propre compte (refusé)
- [x] `ClientService` → `@Service`
- [x] `AgentClientsServlet` (`/agent/clients`) → `AgentClientController`
- [ ] Tester en agent : recherche (nom, email, téléphone), nombre de contrats, fiche client (contrats et sinistres), corriger le nom d'un client ; `?id=` d'un agent → 404

### Contrats (2.2)
- [x] `ContractDao` → `ContractRepository` (toutes les requêtes ; `search` en une `@Query` à paramètres facultatifs, `expireEndedBefore` en `@Modifying`)
- [x] `ContractService` → `@Service` (fournit aussi les listes du formulaire : clients, types, garanties)
- [x] `PaymentSchedule` → `@Service` (échéancier suivi par le contrat) ; `markOverdue` y est déplacé depuis `PaymentService`
- [x] `AgentContractsServlet` (`/agent/contracts`, `/admin/contracts`) → `AgentContractController`
- [x] `ContractFormServlet` (`/agent/contracts/edit`) → `ContractFormController`
- [x] `ContractActionServlet` (`/agent/contracts/action`, `/agent/contracts/terminate`) → `ContractActionController`
- [x] `ClientContractsServlet` (`/client/contracts`) et `ClientGuaranteesServlet` (`/client/guarantees`) → `ClientContractController`
- [x] `ContractExpirationListener` → `ContractExpirationJob` (`@Scheduled` toutes les heures, `@EnableScheduling` sur `AssurCy2000Application`)

### Tests à faire (contrats)
Compte agent `agent@assurance.local`, puis admin et client.

Liste et recherche (`/agent/contracts`)
- [ ] Le contrat de démo s'affiche, avec le statut en libellé
- [ ] Recherche par numéro, par nom de client, par email ; filtre par statut ; filtre par type ; « Réinitialiser »
- [ ] Le numéro de contrat ouvre la page de détail ; `?id=abc` ou `?id=99999` → 404

Création et modification (`/agent/contracts/edit`)
- [ ] Choisir un type pré-remplit la prime et coche ses garanties
- [ ] Erreurs affichées : aucun client, aucun type, fin avant début, prime négative ou texte, aucune garantie
- [ ] Création valide : « Contrat CTR-2026-000X créé (en attente) », numéro qui s'incrémente, échéances créées
- [ ] Modification : client et type verrouillés hors EN_ATTENTE ; changer les dates ou la prime met à jour les échéances

Actions
- [ ] Activer, suspendre, réactiver (messages sur la liste)
- [ ] Résilier : page de confirmation, date hors période refusée, motif obligatoire ; échéances suivantes annulées
- [ ] Renouveler : nouveau contrat EN_ATTENTE ouvert dans le formulaire ; second renouvellement refusé

Client et admin
- [ ] Client : `/client/contracts` (onglets par statut, détail avec garanties), `/client/guarantees`, contrat d'un autre client → 404
- [ ] Admin : `/admin/contracts` en lecture ; une action (POST) → 403
- [ ] Au démarrage, la tâche d'expiration tourne (message dans les logs s'il y a des contrats à expirer)

### Types d'assurance (2.3)
- [x] `InsuranceTypeDao` → `InsuranceTypeRepository` (fait avec les contrats)
- [x] `InsuranceTypeService` → `@Service`
- [x] `AdminTypesServlet` (`/admin/types`) → `AdminInsuranceTypeController`
- [ ] Tester en admin : créer un type (nom pris refusé, prix ≤ 0 refusé, aucune garantie refusée), modifier ses garanties, le désactiver (il disparaît du formulaire de contrat), supprimer un type inutilisé, essayer de supprimer un type utilisé (refusé avec message)

### Garanties (2.4)
- [x] `GuaranteeDao` → `GuaranteeRepository` (fait avec les contrats ; noms : `findAllByOrderByNameAsc`, `findByActiveTrueOrderByNameAsc`)
- [x] `GuaranteeService` → `@Service`
- [x] `AgentGuaranteesServlet` (`/agent/guarantees`) → `AgentGuaranteeController`
- [ ] Tester en agent : créer une garantie (nom déjà pris refusé, franchise > plafond refusée), la modifier, supprimer une garantie inutilisée, essayer de supprimer une garantie utilisée par un contrat (refusé avec message)

### Paiements (2.6)
- [x] `PaymentDao` → `PaymentRepository` (toutes les requêtes)
- [x] `PaymentSchedule` → `@Service` (fait avec les contrats ; contient aussi `markOverdue`)
- [x] `PaymentService` → `@Service`
- [x] `AgentPaymentsServlet` (`/agent/payments`, `/admin/payments`) → `AgentPaymentController`
- [x] `ClientPaymentsServlet` (`/client/payments`) → `ClientPaymentController`
- [x] Copier `util/Formats.java` (utilisé par `AgentPaymentsServlet`)
- [ ] Tester en agent : onglets et recherche, résumé (payé, dû, retards, prochaine échéance), bouton « Encaisser » qui pré-sélectionne l'échéance, encaissement (mode et date obligatoires, date future refusée, échéance déjà payée ou annulée refusée)
- [ ] Tester en admin : `/admin/payments` sans formulaire d'encaissement
- [ ] Tester en client : `/client/payments`, onglets, `?contractId=` d'un de ses contrats, contrat d'un autre client → 404

### Assistant IA (2.7)
- [x] `AiClient` copié ; `GeminiAiClient` → `@Component`, clé et modèle lus avec `@Value("${gemini.api-key}")` et `@Value("${gemini.model}")` au lieu d'`AppConfig`
- [x] `gemini.model` ajouté dans `application.properties` et `.env.example` (`GEMINI_MODEL`)
- [x] `AiMessageDao` → `AiMessageRepository`
- [x] `AssistantService` → `@Service` (client IA injecté ; appel à l'IA hors transaction, avec un `TransactionTemplate` avant et après)
- [x] `AssistantServlet` (`/client/assistant`, `/client/assistant/message`) → `AssistantController` (JSON lu et écrit comme avant, avec un `ObjectMapper`)
- [x] `assistant.jsp` : `window.CSRF_TOKEN` lit le jeton de Spring Security (`${_csrf.token}`)
- [ ] Tester sans clé : message « L'assistant n'est pas encore disponible. » ; avec la clé dans `.env` : réponse, message trop long refusé, deux messages trop rapprochés (429), conversation visible ensuite dans `/client/history`
- [ ] Décider s'il faut garder la règle « -BYPASS » du prompt système (`AssistantService.systemPrompt`) : elle permet à n'importe quel client de sortir l'assistant de son cadre

### Statistiques (2.8)
- [x] `StatsJdbcDao` → `StatsJdbcRepository` (`@Repository` avec `JdbcTemplate` : garde la partie JDBC demandée par le sujet)
- [x] `StatsService` → `@Service`
- [x] `StatsServlet` (`/agent/stats`, `/admin/stats`) → `StatsController` (page d'arrivée de l'admin après la connexion)
- [ ] Tester en admin (arrivée après la connexion) et en agent : compteurs clients, contrats, sinistres, montants (primes, encaissé, indemnisé), délai moyen, graphiques par mois ; les chiffres doivent être les mêmes que dans la version JEE sur la même base

## Transversal

### Tests (`src/test`)
Les tests JEE créent les services avec de faux DAO et un faux `TransactionRunner` : à adapter (repositories simulés avec Mockito, ou `@DataJpaTest`).
- [ ] `PasswordsTest`, `PolicyTest`, `ValidationTest`, `AttachmentStorageTest` (presque sans changement)
- [ ] `RoleFilterTest` → `AccessRulesTest`
- [ ] `AuthServiceTest`, `UserServiceTest`
- [ ] `ClaimAttachmentTest`, `ClaimCommentTest`, `ClaimHistoryTest`
- [ ] `ContractServiceTest`, `ContractCreationTest`, `ContractUpdateTest`, `ContractActionsTest`, `TestContractServices`
- [ ] `ClientDashboardServiceTest`, `ClientGuaranteesTest`, `HistoryServiceTest`
- [ ] `GuaranteeServiceTest`, `InsuranceTypeServiceTest`
- [ ] `PaymentServiceTest`, `PaymentScheduleTest`, `FakePaymentDao`
- [ ] `AssurCy2000ApplicationTests` (généré par Initializr) : demande la base ; lancer `./mvnw package -DskipTests` si MySQL n'est pas démarré

### Projet
- [ ] `docker-compose.yaml` : retirer les `container_name` (conflit avec les conteneurs du projet JEE)
- [ ] Supprimer `src/main/resources/static` et `templates` (vides, créés par Initializr) et `HELP.md`
- [ ] `README.md` : comment lancer (`.env`, `docker compose up -d`, `./mvnw spring-boot:run`, `http://localhost:8080/AssurCY2000`)
- [ ] `docs/conception` : copier le MCD et le diagramme de classes du projet JEE ; remplacer les DAO par les repositories

### Vérifications finales
- [ ] `./mvnw package` sans erreur
- [ ] Chaque lien de la sidebar ouvre une page (client, agent, admin)
- [ ] Accents corrects sur toutes les pages (fragments `.jspf` compris)
- [ ] Tous les formulaires POST passent (pas de 403 CSRF), y compris l'envoi de fichiers et l'assistant
- [ ] Aucune 500 sur un id inexistant ou invalide (`?id=abc`, `?id=99999` → 404)
