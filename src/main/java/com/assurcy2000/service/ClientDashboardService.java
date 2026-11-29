package com.assurcy2000.service;

import com.assurcy2000.dto.ClientDashboard;
import com.assurcy2000.dto.PaymentFilter;
import com.assurcy2000.dto.SessionUser;
import com.assurcy2000.model.Claim;
import com.assurcy2000.model.Contract;
import com.assurcy2000.model.Payment;
import com.assurcy2000.model.enums.ContractStatus;
import com.assurcy2000.repository.ClaimRepository;
import com.assurcy2000.repository.ContractRepository;
import com.assurcy2000.repository.PaymentRepository;
import com.assurcy2000.security.Policy;
import org.hibernate.Hibernate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

import static com.assurcy2000.security.Permission.*;

/**
 * Tableau de bord du client : résumé de ses contrats, de ses sinistres et de ses paiements.
 * C'est la page d'arrivée du client après la connexion ({@code SessionUser.homePath}).
 */
@Service
public class ClientDashboardService {

    /** Nombre de contrats affichés dans « Mes contrats récents ». */
    static final int RECENT_CONTRACTS = 3;
    /** Nombre de paiements affichés dans « Derniers paiements ». */
    static final int RECENT_PAYMENTS = 5;

    private final ContractRepository contracts;
    private final ClaimRepository claims;
    private final PaymentRepository payments;
    /** Horloge utilisée pour « aujourd'hui » : remplaçable dans les tests. */
    private final Clock clock;

    /**
     * Constructeur utilisé par Spring ({@code @Autowired} : la classe en a deux), avec l'horloge du système.
     */
    @Autowired
    public ClientDashboardService(ContractRepository contracts, ClaimRepository claims, PaymentRepository payments) {
        this(contracts, claims, payments, Clock.systemDefaultZone());
    }

    /**
     * Constructeur pour les tests, avec une horloge fixe.
     */
    ClientDashboardService(ContractRepository contracts, ClaimRepository claims, PaymentRepository payments,
                           Clock clock) {
        this.contracts = contracts;
        this.claims = claims;
        this.payments = payments;
        this.clock = clock;
    }

    /**
     * Résumé affiché sur {@code /client/dashboard}.
     *
     * @param actor client connecté
     * @return compteurs, contrats récents, dernier sinistre, prochaine échéance et derniers paiements
     * @throws com.assurcy2000.service.exceptions.ForbiddenException s'il manque un des droits de lecture
     */
    @Transactional(readOnly = true)
    public ClientDashboard forClient(SessionUser actor) {
        // Le tableau de bord client regroupe contrats, sinistres et paiements : il faut lire les trois.
        Policy.require(actor, CONTRACT_READ_OWN);
        Policy.require(actor, CLAIM_READ_OWN);
        Policy.require(actor, PAYMENT_READ_OWN);
        LocalDate today = LocalDate.now(clock);

        // Tous les contrats avec leurs garanties (une requête) : le plus récent d'abord.
        List<Contract> clientContracts = contracts.findByClientWithGuarantees(
                actor.id(), Arrays.asList(ContractStatus.values()));
        List<Claim> clientClaims = claims.findByClient(actor.id());
        List<Payment> clientPayments = payments.findByClient(actor.id());

        int active = count(clientContracts, ContractStatus.ACTIF);
        int pending = count(clientContracts, ContractStatus.EN_ATTENTE);
        BigDecimal premiums = clientContracts.stream()
                .filter(c -> c.getStatus() == ContractStatus.ACTIF)
                .map(Contract::getPremium)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        int open = (int) clientClaims.stream().filter(c -> c.getStatus().isOpen()).count();
        // Sinistre suivi sur le tableau de bord : le plus récemment déclaré parmi ceux encore en cours ;
        // s'il n'y en a aucun, le plus récent tout court (pour afficher son issue).
        Comparator<Claim> byDeclaration = Comparator.comparing(Claim::getDeclaredAt, Comparator.nullsFirst(Comparator.naturalOrder()));
        Claim lastClaim = clientClaims.stream()
                .filter(c -> c.getStatus().isOpen())
                .max(byDeclaration)
                .orElseGet(() -> clientClaims.stream().max(byDeclaration).orElse(null));

        Payment next = clientPayments.stream()
                .filter(p -> p.getStatus().isUnpaid())
                .min(Comparator.comparing(Payment::getDueDate))
                .orElse(null);
        List<Payment> recent = clientPayments.stream()
                .filter(p -> PaymentFilter.HISTORY.accepts(p, today))
                .sorted(PaymentFilter.HISTORY.order())
                .limit(RECENT_PAYMENTS)
                .toList();
        List<Contract> recentContracts = clientContracts.stream().limit(RECENT_CONTRACTS).toList();

        // La page est affichée après la fin de la transaction : on charge maintenant ce que la JSP lira.
        if (lastClaim != null) Hibernate.initialize(lastClaim.getContract().getInsuranceType());
        if (next != null) Hibernate.initialize(next.getContract().getInsuranceType());
        recent.forEach(p -> Hibernate.initialize(p.getContract().getInsuranceType()));

        return new ClientDashboard(recentContracts, clientContracts.size(), active, pending, premiums,
                open, lastClaim, next, recent);
    }

    private static int count(List<Contract> contracts, ContractStatus status) {
        return (int) contracts.stream().filter(c -> c.getStatus() == status).count();
    }
}
