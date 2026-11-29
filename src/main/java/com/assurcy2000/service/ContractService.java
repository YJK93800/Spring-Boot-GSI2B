package com.assurcy2000.service;

import com.assurcy2000.dto.SessionUser;
import com.assurcy2000.dto.request.ContractSearchRequest;
import com.assurcy2000.dto.request.CreateContractRequest;
import com.assurcy2000.model.Contract;
import com.assurcy2000.model.Guarantee;
import com.assurcy2000.model.InsuranceType;
import com.assurcy2000.model.Role;
import com.assurcy2000.model.User;
import com.assurcy2000.model.enums.ContractStatus;
import com.assurcy2000.repository.ContractRepository;
import com.assurcy2000.repository.GuaranteeRepository;
import com.assurcy2000.repository.InsuranceTypeRepository;
import com.assurcy2000.repository.UserRepository;
import com.assurcy2000.security.Policy;
import com.assurcy2000.service.exceptions.NotFoundException;
import com.assurcy2000.service.exceptions.ValidationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import static com.assurcy2000.security.Permission.*;

/**
 * Contrats : création, modification, consultation et actions de statut (activer, suspendre,
 * résilier, renouveler), ainsi que l'expiration automatique.
 * <p>
 * Les échéances de paiement suivent le contrat ({@link PaymentSchedule}), dans la même transaction.
 * Un client ne voit que ses contrats ; un contrat qu'il ne peut pas lire est « introuvable » (404).
 * <p>
 * Transactions : {@code @Transactional} sur chaque méthode publique remplace {@code tx.inTransaction(...)} ;
 * les méthodes appelées depuis une autre méthode de la classe (ex. {@link #get} depuis {@link #activate})
 * partagent sa transaction.
 */
@Service
public class ContractService {

    /** Numéros de contrat : CTR-<année>-<compteur sur 4 chiffres>, ex. CTR-2026-0001 (voir ReferenceNumbers). */
    static final String NUMBER_PREFIX = "CTR-";
    /** Largeur du compteur des numéros de contrat. */
    static final int NUMBER_DIGITS = 4;

    private final ContractRepository contracts;
    private final UserRepository users;
    private final InsuranceTypeRepository insuranceTypes;
    private final GuaranteeRepository guarantees;
    private final PaymentSchedule schedule;

    /**
     * Spring appelle ce constructeur et lui passe les beans (injection par constructeur).
     */
    public ContractService(ContractRepository contracts, UserRepository users, InsuranceTypeRepository insuranceTypes,
                           GuaranteeRepository guarantees, PaymentSchedule schedule) {
        this.contracts = contracts;
        this.users = users;
        this.insuranceTypes = insuranceTypes;
        this.guarantees = guarantees;
        this.schedule = schedule;
    }

    // ---------------------------------------------------------------- création et modification

    /**
     * Crée un contrat EN_ATTENTE pour un client. Le format des champs a déjà été vérifié par le contrôleur ;
     * ici on vérifie ce qui demande la base : client, type actif, garanties proposées par ce type.
     * Prime vide = prix de base du type. L'agent connecté devient le gestionnaire du contrat.
     * Les échéances mensuelles sont créées dans la même transaction (PaymentSchedule).
     * <p>
     * Droit requis : {@code CONTRACT_WRITE}.
     *
     * @param actor agent connecté
     * @param req   formulaire de contrat, déjà vérifié par le contrôleur
     * @return le contrat créé
     * @throws ValidationException si le client n'existe pas, si le type est inconnu ou désactivé, ou si une garantie
     *                             n'est pas proposée par le type
     */
    @Transactional
    public Contract create(SessionUser actor, CreateContractRequest req) {
        Policy.require(actor, CONTRACT_WRITE);
        User client = findClient(req.clientId());
        InsuranceType type = findActiveType(req.insuranceTypeId());
        Set<Guarantee> chosen = guaranteesOfType(type, req.guaranteeIds());

        Contract contract = new Contract(nextNumber(), req.startDate(), req.endDate(),
                req.premium() != null ? req.premium() : type.getBasePrice(), client, type);
        contract.setStatus(ContractStatus.EN_ATTENTE);
        contract.setAgent(users.getReferenceById(actor.id()));
        contract.setGuarantees(chosen);
        Contract saved = contracts.save(contract);
        schedule.generate(saved);
        return saved;
    }

    /**
     * Modifie un contrat (même formulaire que la création).
     * <ul>
     *   <li>Dates, prime et garanties : toujours modifiables (sauf contrat résilié ou expiré).</li>
     *   <li>Client et type d'assurance : seulement tant que le contrat est {@code EN_ATTENTE}.</li>
     *   <li>Statut : jamais ici, uniquement par les actions (activer, suspendre, résilier, renouveler).</li>
     *   <li>Numéro : jamais.</li>
     * </ul>
     * Prime vide = prime actuelle conservée.
     * L'échéancier suit les nouvelles dates et la nouvelle prime (échéances payées inchangées).
     * <p>
     * Droit requis : {@code CONTRACT_WRITE}.
     *
     * @param actor agent connecté
     * @param id    identifiant du contrat
     * @param req   formulaire de contrat
     * @return le contrat modifié
     * @throws NotFoundException   si le contrat n'existe pas
     * @throws ValidationException si le contrat est résilié ou expiré, si le client ou le type change alors qu'il
     *                             n'est plus en attente, ou si une garantie n'est pas proposée par le type
     */
    @Transactional
    public Contract update(SessionUser actor, Long id, CreateContractRequest req) {
        Policy.require(actor, CONTRACT_WRITE);
        Contract contract = contracts.findWithDetailsById(id)
                .orElseThrow(() -> new NotFoundException("Contrat introuvable."));

        if (!contract.getStatus().isInForce()) {
            throw new ValidationException(Map.of("status",
                    "Un contrat " + contract.getStatus().getLabel().toLowerCase() + " ne peut plus être modifié."));
        }

        boolean clientChanged = !contract.getClient().getId().equals(req.clientId());
        boolean typeChanged = !contract.getInsuranceType().getId().equals(req.insuranceTypeId());
        if (contract.getStatus() != ContractStatus.EN_ATTENTE && (clientChanged || typeChanged)) {
            Map<String, String> errors = new LinkedHashMap<>();
            String msg = "Modifiable seulement tant que le contrat est en attente.";
            if (clientChanged) errors.put("clientId", msg);
            if (typeChanged) errors.put("insuranceTypeId", msg);
            throw new ValidationException(errors);
        }
        if (clientChanged) contract.setClient(findClient(req.clientId()));
        if (typeChanged) contract.setInsuranceType(findActiveType(req.insuranceTypeId()));

        contract.setGuarantees(guaranteesOfType(contract.getInsuranceType(), req.guaranteeIds()));
        contract.setStartDate(req.startDate());
        contract.setEndDate(req.endDate());
        if (req.premium() != null) contract.setPremium(req.premium());
        Contract updated = contracts.save(contract);
        schedule.resync(updated);
        return updated;
    }

    /**
     * @throws ValidationException si l'utilisateur n'existe pas ou n'est pas un client
     */
    private User findClient(Long clientId) {
        return users.findWithRoleById(clientId)
                .filter(User::isClient)
                .orElseThrow(() -> new ValidationException(Map.of("clientId", "Client introuvable.")));
    }

    /**
     * @return le type, avec ses garanties
     * @throws ValidationException si le type n'existe pas ou est désactivé
     */
    private InsuranceType findActiveType(Long typeId) {
        return insuranceTypes.findWithGuaranteesById(typeId)
                .filter(InsuranceType::isActive)
                .orElseThrow(() -> new ValidationException(Map.of("insuranceTypeId",
                        "Type d'assurance introuvable ou désactivé.")));
    }

    /**
     * Les garanties choisies, à condition qu'elles soient toutes proposées par le type (sinon erreur sur le formulaire).
     *
     * @throws ValidationException si une garantie n'est pas proposée par le type
     */
    private Set<Guarantee> guaranteesOfType(InsuranceType type, Set<Long> guaranteeIds) {
        Set<Guarantee> offered = offeredBy(type, guaranteeIds);
        if (offered.size() != guaranteeIds.size()) {
            throw new ValidationException(Map.of("guaranteeIds",
                    "Certaines garanties choisies ne sont pas proposées pour « " + type.getName() + " »."));
        }
        return offered;
    }

    /**
     * Parmi les garanties guaranteeIds, celles que le type propose (les autres sont ignorées).
     */
    private Set<Guarantee> offeredBy(InsuranceType type, Set<Long> guaranteeIds) {
        Set<Guarantee> offered = new HashSet<>();
        for (Guarantee g : guarantees.findByInsuranceType(type.getId())) {
            if (guaranteeIds.contains(g.getId())) offered.add(g);
        }
        return offered;
    }

    /**
     * @return le prochain numéro de contrat de l'année en cours, ex. CTR-2026-0001
     */
    private String nextNumber() {
        return ReferenceNumbers.next(NUMBER_PREFIX, NUMBER_DIGITS, contracts::findMaxNumberWithPrefix);
    }

    // ---------------------------------------------------------------- listes du formulaire de contrat

    /**
     * Clients proposés dans le formulaire de contrat.
     * <p>
     * Les trois méthodes de cette section remplacent les appels à {@code UserService.listClients},
     * {@code InsuranceTypeService.listActive / listAll} et {@code GuaranteeService.listActive} faits par les
     * servlets des contrats : les contrôleurs des contrats n'ont ainsi besoin que de ce service.
     *
     * @param actor agent connecté
     * @return les clients, triés par nom
     */
    @Transactional(readOnly = true)
    public List<User> clientsForForm(SessionUser actor) {
        Policy.require(actor, CLIENT_READ);
        return users.findByRole(Role.CLIENT);
    }

    /**
     * Types d'assurance proposés : seulement les actifs pour le formulaire, tous pour le filtre de la liste.
     *
     * @param actor      utilisateur connecté
     * @param activeOnly {@code true} pour le formulaire de contrat, {@code false} pour le filtre de recherche
     * @return les types, avec leurs garanties, triés par nom
     */
    @Transactional(readOnly = true)
    public List<InsuranceType> insuranceTypes(SessionUser actor, boolean activeOnly) {
        Policy.requireLoggedIn(actor);
        return activeOnly ? insuranceTypes.findAllActiveWithGuarantees() : insuranceTypes.findAllWithGuarantees();
    }

    /**
     * Garanties actives proposées dans le formulaire de contrat.
     *
     * @param actor utilisateur connecté
     * @return les garanties actives, triées par nom
     */
    @Transactional(readOnly = true)
    public List<Guarantee> activeGuarantees(SessionUser actor) {
        Policy.requireLoggedIn(actor);
        return guarantees.findByActiveTrueOrderByNameAsc();
    }

    // ---------------------------------------------------------------- consultation

    /**
     * Contrats visibles par l'utilisateur : un client ne lit que les siens, l'agent et l'admin
     * lisent ceux de tous les clients.
     *
     * @param actor utilisateur connecté
     * @return les contrats, du plus récent au plus ancien
     */
    @Transactional(readOnly = true)
    public List<Contract> listFor(SessionUser actor) {
        if (Policy.readsAll(actor, CONTRACT_READ_ALL, CONTRACT_READ_OWN)) return contracts.findAllWithDetails();
        return contracts.findByClient(actor.id());
    }

    /**
     * Page « Mes garanties » : les contrats en cours du client connecté, avec leurs garanties.
     * Droit requis : {@code CONTRACT_READ_OWN}.
     *
     * @param actor client connecté
     * @return les contrats en cours (actifs, suspendus, en attente)
     */
    @Transactional(readOnly = true)
    public List<Contract> listOwnWithGuarantees(SessionUser actor) {
        Policy.require(actor, CONTRACT_READ_OWN);
        return contracts.findByClientWithGuarantees(actor.id(), ContractStatus.IN_FORCE);
    }

    /**
     * Contrats actifs du client connecté : ceux sur lesquels il peut déclarer un sinistre.
     * Droit requis : {@code CONTRACT_READ_OWN}.
     *
     * @param actor client connecté
     * @return les contrats actifs du client
     */
    @Transactional(readOnly = true)
    public List<Contract> listOwnActive(SessionUser actor) {
        Policy.require(actor, CONTRACT_READ_OWN);
        return contracts.findByClientAndStatus(actor.id(), ContractStatus.ACTIF);
    }

    /**
     * Un contrat, si l'utilisateur a le droit de le lire : un client ne lit que les siens et ne peut
     * pas trouver le contrat d'un autre client à partir de son id.
     *
     * @param actor utilisateur connecté
     * @param id    identifiant du contrat
     * @return le contrat, avec ses garanties et le contrat qu'il renouvelle
     * @throws NotFoundException si le contrat n'existe pas ou si l'utilisateur ne peut pas le lire
     */
    @Transactional(readOnly = true)
    public Contract get(SessionUser actor, Long id) {
        return contracts.findWithDetailsById(id)
                .filter(c -> Policy.canRead(actor, CONTRACT_READ_ALL, CONTRACT_READ_OWN, c.getClient().getId()))
                .orElseThrow(() -> new NotFoundException("Contrat introuvable."));
    }

    /**
     * Contrat issu du renouvellement de celui-ci, s'il existe (même règle d'accès que get).
     *
     * @param actor utilisateur connecté
     * @param id    identifiant du contrat renouvelé
     * @return le contrat de renouvellement, ou {@link Optional#empty()} s'il n'y en a pas
     * @throws NotFoundException si le contrat n'existe pas ou si l'utilisateur ne peut pas le lire
     */
    @Transactional(readOnly = true)
    public Optional<Contract> findRenewal(SessionUser actor, Long id) {
        Contract contract = get(actor, id);
        return contracts.findRenewalOf(contract.getId());
    }

    /**
     * Recherche réservée aux agents et à l'admin (tous les contrats).
     * Droit requis : {@code CONTRACT_READ_ALL}.
     *
     * @param actor    agent ou administrateur connecté
     * @param criteria critères de recherche
     * @return les contrats trouvés
     */
    @Transactional(readOnly = true)
    public List<Contract> search(SessionUser actor, ContractSearchRequest criteria) {
        Policy.require(actor, CONTRACT_READ_ALL);
        return contracts.search(criteria);
    }

    /* ------------------------------------------------------------------
     * Actions de statut (boutons de la liste des contrats)
     *   EN_ATTENTE ─activer─▶ ACTIF ─suspendre─▶ SUSPENDU ─activer─▶ ACTIF
     *   EN_ATTENTE / ACTIF / SUSPENDU ─résilier─▶ RESILIE (définitif)
     *   ACTIF / EXPIRE ─renouveler─▶ nouveau contrat EN_ATTENTE lié à l'ancien
     * ------------------------------------------------------------------ */

    /**
     * Active un contrat en attente ou suspendu, à condition que sa période ne soit pas terminée.
     * Droit requis : {@code CONTRACT_WRITE}.
     *
     * @param actor agent connecté
     * @param id    identifiant du contrat
     * @return le contrat activé
     * @throws ValidationException si le contrat n'est ni en attente ni suspendu, ou si sa période est terminée
     * @throws NotFoundException   si le contrat n'existe pas
     */
    @Transactional
    public Contract activate(SessionUser actor, Long id) {
        Policy.require(actor, CONTRACT_WRITE);
        Contract contract = get(actor, id);
        if (!contract.getStatus().isActivatable()) {
            throw new ValidationException(Map.of("status", "Seul un contrat en attente ou suspendu peut être activé."));
        }
        if (contract.getEndDate().isBefore(LocalDate.now())) {
            throw new ValidationException(Map.of("status",
                    "La période de ce contrat est terminée : renouvelez-le plutôt que de l'activer."));
        }
        contract.setStatus(ContractStatus.ACTIF);
        return contracts.save(contract);
    }

    /**
     * Suspend un contrat actif.
     * Droit requis : {@code CONTRACT_WRITE}.
     *
     * @param actor agent connecté
     * @param id    identifiant du contrat
     * @return le contrat suspendu
     * @throws ValidationException si le contrat n'est pas actif
     * @throws NotFoundException   si le contrat n'existe pas
     */
    @Transactional
    public Contract suspend(SessionUser actor, Long id) {
        Policy.require(actor, CONTRACT_WRITE);
        Contract contract = get(actor, id);
        if (!contract.getStatus().isSuspendable()) {
            throw new ValidationException(Map.of("status", "Seul un contrat actif peut être suspendu."));
        }
        contract.setStatus(ContractStatus.SUSPENDU);
        return contracts.save(contract);
    }

    /**
     * Résilie un contrat (définitif). La date doit être dans la période du contrat
     * (contrainte chk_contrat_date_resil) et le motif est obligatoire.
     * Les échéances non payées après la date de résiliation sont annulées.
     * Droit requis : {@code CONTRACT_WRITE}.
     *
     * @param actor  agent connecté
     * @param id     identifiant du contrat
     * @param date   date de résiliation
     * @param reason motif de résiliation
     * @return le contrat résilié
     * @throws ValidationException si le contrat est déjà résilié ou expiré, ou si la date est hors de sa période
     * @throws NotFoundException   si le contrat n'existe pas
     */
    @Transactional
    public Contract terminate(SessionUser actor, Long id, LocalDate date, String reason) {
        Policy.require(actor, CONTRACT_WRITE);
        Contract contract = get(actor, id);
        if (!contract.getStatus().isInForce()) {
            throw new ValidationException(Map.of("status", "Ce contrat est déjà résilié ou expiré."));
        }
        if (date.isBefore(contract.getStartDate()) || date.isAfter(contract.getEndDate())) {
            throw new ValidationException(Map.of("terminationDate",
                    "La date de résiliation doit être comprise dans la période du contrat."));
        }
        contract.setStatus(ContractStatus.RESILIE);
        contract.setTerminationDate(date);
        contract.setTerminationReason(reason);
        schedule.cancelAfter(contract, date);
        return contracts.save(contract);
    }

    /**
     * Renouvelle un contrat actif ou expiré : nouveau contrat EN_ATTENTE pour la période suivante
     * (début = lendemain de la fin, durée 1 an), même client, type, prime et garanties encore proposées.
     * Un contrat ne se renouvelle qu'une fois. Les échéances du nouveau contrat sont créées.
     * Droit requis : {@code CONTRACT_WRITE}.
     *
     * @param actor agent connecté
     * @param id    identifiant du contrat à renouveler
     * @return le nouveau contrat (en attente)
     * @throws ValidationException si le contrat n'est ni actif ni expiré, s'il a déjà été renouvelé, ou si son type
     *                             n'est plus proposé
     * @throws NotFoundException   si le contrat n'existe pas
     */
    @Transactional
    public Contract renew(SessionUser actor, Long id) {
        Policy.require(actor, CONTRACT_WRITE);
        Contract previous = get(actor, id);
        if (!previous.getStatus().isRenewable()) {
            throw new ValidationException(Map.of("status", "Seul un contrat actif ou expiré peut être renouvelé."));
        }
        contracts.findRenewalOf(previous.getId()).ifPresent(r -> {
            throw new ValidationException(Map.of("status",
                    "Ce contrat a déjà été renouvelé (" + r.getNumber() + ")."));
        });
        InsuranceType type = previous.getInsuranceType();
        if (!type.isActive()) {
            throw new ValidationException(Map.of("status",
                    "Le type « " + type.getName() + " » n'est plus proposé : créez un nouveau contrat."));
        }

        // Garanties de l'ancien contrat encore proposées par le type
        Set<Long> previousIds = previous.getGuarantees().stream().map(Guarantee::getId).collect(Collectors.toSet());
        Set<Guarantee> kept = offeredBy(type, previousIds);

        LocalDate start = previous.getEndDate().plusDays(1);
        Contract renewal = new Contract(nextNumber(), start, start.plusYears(1).minusDays(1),
                previous.getPremium(), previous.getClient(), type);
        renewal.setStatus(ContractStatus.EN_ATTENTE);
        renewal.setAgent(users.getReferenceById(actor.id()));
        renewal.setPreviousContract(previous);
        renewal.setGuarantees(kept);
        Contract saved = contracts.save(renewal);
        schedule.generate(saved);
        return saved;
    }

    /**
     * Tâche système ({@code ContractExpirationJob}) : les contrats actifs ou suspendus dont la date de fin
     * est passée deviennent EXPIRE. Pas d'utilisateur connecté, donc pas de vérification de droits.
     *
     * @return nombre de contrats expirés
     */
    @Transactional
    public int expireEndedContracts() {
        return contracts.expireEndedBefore(LocalDate.now());
    }
}
