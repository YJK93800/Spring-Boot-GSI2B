package com.assurcy2000.service;

import com.assurcy2000.dto.PaymentFilter;
import com.assurcy2000.dto.PaymentSummary;
import com.assurcy2000.dto.SessionUser;
import com.assurcy2000.model.Contract;
import com.assurcy2000.model.Payment;
import com.assurcy2000.model.User;
import com.assurcy2000.model.enums.PaymentMethod;
import com.assurcy2000.model.enums.PaymentStatus;
import com.assurcy2000.repository.PaymentRepository;
import com.assurcy2000.repository.UserRepository;
import com.assurcy2000.security.Policy;
import com.assurcy2000.service.exceptions.NotFoundException;
import com.assurcy2000.service.exceptions.ValidationException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static com.assurcy2000.security.Permission.*;

/**
 * Paiements : consultation (client, agent, admin), filtres et résumé, encaissement d'une échéance par l'agent.
 * <p>
 * Les échéances sont créées et mises à jour avec le contrat par {@link PaymentSchedule}, qui fait aussi
 * passer les échéances dépassées en retard (tâche automatique).
 */
@Service
public class PaymentService {

    /** L'agent peut encaisser les échéances dues jusqu'à un mois à l'avance. */
    static final int PAYABLE_AHEAD_MONTHS = 1;

    private final PaymentRepository payments;
    private final ContractService contractService;
    private final UserRepository users;
    /** Horloge utilisée pour « aujourd'hui » : remplaçable dans les tests. */
    private final Clock clock;

    /**
     * Constructeur utilisé par Spring ({@code @Autowired} : la classe en a deux), avec l'horloge du système.
     */
    @Autowired
    public PaymentService(PaymentRepository payments, ContractService contractService, UserRepository users) {
        this(payments, contractService, users, Clock.systemDefaultZone());
    }

    /**
     * Constructeur pour les tests, avec une horloge fixe.
     */
    PaymentService(PaymentRepository payments, ContractService contractService, UserRepository users, Clock clock) {
        this.payments = payments;
        this.contractService = contractService;
        this.users = users;
        this.clock = clock;
    }

    /**
     * @return la date du jour selon l'horloge du service
     */
    public LocalDate today() {
        return LocalDate.now(clock);
    }

    /**
     * Paiements visibles par l'utilisateur : ceux d'un contrat s'il est précisé (et lisible),
     * sinon tous pour l'agent et l'admin, les siens pour un client.
     *
     * @param actor      utilisateur connecté
     * @param contractId contrat dont on veut les échéances, ou {@code null}
     * @return les paiements, avec leur contrat et le client
     * @throws NotFoundException si le contrat n'existe pas ou si l'utilisateur ne peut pas le lire
     */
    @Transactional(readOnly = true)
    public List<Payment> visible(SessionUser actor, Long contractId) {
        if (contractId != null) {
            contractService.get(actor, contractId); // vérifie l'accès au contrat, dans la même transaction
            return payments.findByContract(contractId);
        }
        if (Policy.readsAll(actor, PAYMENT_READ_ALL, PAYMENT_READ_OWN)) return payments.findAllWithDetails();
        return payments.findByClient(actor.id());
    }

    /**
     * Filtre (onglet) et recherche, sur une liste déjà chargée.
     *
     * @param list   paiements visibles
     * @param filter onglet choisi
     * @param query  mot-clé (numéro de contrat, nom, prénom ou email du client), ou {@code null}
     * @return les paiements retenus, dans l'ordre de l'onglet
     */
    public List<Payment> filter(List<Payment> list, PaymentFilter filter, String query) {
        LocalDate today = today();
        String q = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        return list.stream()
                .filter(p -> filter.accepts(p, today))
                .filter(p -> q.isEmpty() || matches(p, q))
                .sorted(filter.order())
                .toList();
    }

    /**
     * Résumé affiché en haut de la page (total payé, reste dû, retards, prochaine échéance).
     *
     * @param list paiements visibles
     * @return le résumé
     */
    public PaymentSummary summary(List<Payment> list) {
        return PaymentSummary.of(list, today());
    }

    private static boolean matches(Payment p, String q) {
        Contract c = p.getContract();
        User client = c.getClient();
        return contains(c.getNumber(), q)
                || contains(client.getLastName(), q)
                || contains(client.getFirstName(), q)
                || contains(client.getFirstName() + " " + client.getLastName(), q)
                || contains(client.getEmail(), q);
    }

    private static boolean contains(String value, String q) {
        return value != null && value.toLowerCase(Locale.ROOT).contains(q);
    }

    /**
     * Échéances que l'agent peut encaisser : non payées, dues au plus tard dans un mois.
     *
     * @param actor agent connecté
     * @return les échéances à encaisser
     * @throws com.assurcy2000.service.exceptions.ForbiddenException sans le droit {@code PAYMENT_WRITE}
     */
    @Transactional(readOnly = true)
    public List<Payment> payable(SessionUser actor) {
        Policy.require(actor, PAYMENT_WRITE);
        return payments.findUnpaidDueUntil(today().plusMonths(PAYABLE_AHEAD_MONTHS));
    }

    /**
     * Enregistre le paiement d'une échéance.
     *
     * @param actor       agent connecté (enregistré comme auteur de l'encaissement)
     * @param paymentId   échéance payée
     * @param method      mode de paiement
     * @param paymentDate date du paiement (pas dans le futur)
     * @return l'échéance payée
     * @throws ValidationException si une saisie manque, si la date est dans le futur, ou si l'échéance
     *                             est introuvable, déjà payée ou annulée
     */
    @Transactional
    public Payment markPaid(SessionUser actor, Long paymentId, PaymentMethod method, LocalDate paymentDate) {
        Policy.require(actor, PAYMENT_WRITE);
        if (method == null) throw new ValidationException(Map.of("paymentMethod", "Choisissez le mode de paiement."));
        if (paymentDate == null) throw new ValidationException(Map.of("paymentDate", "La date de paiement est obligatoire."));
        if (paymentDate.isAfter(today())) {
            throw new ValidationException(Map.of("paymentDate", "La date de paiement ne peut pas être dans le futur."));
        }
        Payment payment = payments.findWithDetailsById(paymentId)
                .orElseThrow(() -> new ValidationException(Map.of("paymentId", "Échéance introuvable.")));
        if (payment.getStatus() == PaymentStatus.EFFECTUE) {
            throw new ValidationException(Map.of("paymentId", "Cette échéance est déjà payée."));
        }
        if (payment.getStatus() == PaymentStatus.ANNULE) {
            throw new ValidationException(Map.of("paymentId", "Cette échéance est annulée (contrat résilié)."));
        }
        payment.setStatus(PaymentStatus.EFFECTUE);
        payment.setPaymentDate(paymentDate);
        payment.setMethod(method);
        payment.setRecordedBy(users.getReferenceById(actor.id()));
        return payments.save(payment);
    }

    /**
     * Un paiement (agent et admin).
     *
     * @param actor     agent ou administrateur connecté
     * @param paymentId identifiant du paiement
     * @return le paiement, avec son contrat et le client
     * @throws NotFoundException s'il n'existe pas
     */
    @Transactional(readOnly = true)
    public Payment get(SessionUser actor, Long paymentId) {
        Policy.require(actor, PAYMENT_READ_ALL);
        return payments.findWithDetailsById(paymentId)
                .orElseThrow(() -> new NotFoundException("Paiement introuvable."));
    }
}
