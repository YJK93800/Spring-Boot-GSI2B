package com.assurcy2000.controller.client;

import com.assurcy2000.dto.SessionUser;
import com.assurcy2000.model.Claim;
import com.assurcy2000.model.Contract;
import com.assurcy2000.model.Payment;
import com.assurcy2000.model.enums.ContractStatus;
import com.assurcy2000.model.enums.PaymentStatus;
import com.assurcy2000.service.ClaimService;
import com.assurcy2000.service.ContractService;
import com.assurcy2000.service.PaymentService;
import com.assurcy2000.util.Ids;
import com.assurcy2000.util.Views;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.Comparator;
import java.util.List;

/**
 * Contrats et garanties du client connecté (remplace {@code ClientContractsServlet} et {@code ClientGuaranteesServlet}).
 * <ul>
 *   <li>{@code GET /client/contracts?status=...} : mes contrats, avec onglets par statut ;</li>
 *   <li>{@code GET /client/contracts?id=12} : détail d'un de mes contrats et de ses garanties ;</li>
 *   <li>{@code GET /client/guarantees} : mes contrats en cours avec leurs garanties.</li>
 * </ul>
 */
@Controller
public class ClientContractController {

    private final ContractService contractService;
    private final PaymentService paymentService;
    private final ClaimService claimService;

    public ClientContractController(ContractService contractService, PaymentService paymentService,
                                    ClaimService claimService) {
        this.contractService = contractService;
        this.paymentService = paymentService;
        this.claimService = claimService;
    }

    /**
     * @param status onglet choisi ({@code null} ou inconnu = « Tous »)
     */
    @GetMapping(value = "/client/contracts", params = "!id")
    public String list(@AuthenticationPrincipal SessionUser me,
                       @RequestParam(name = "status", required = false) String status, Model model) {
        List<Contract> all = contractService.listFor(me);
        ContractStatus selected = Ids.optionalEnum(status, ContractStatus.class);
        model.addAttribute("contracts", selected == null ? all
                : all.stream().filter(c -> c.getStatus() == selected).toList());
        model.addAttribute("statuses", ContractStatus.values());
        model.addAttribute("selectedStatus", selected);
        model.addAttribute("totalCount", all.size());
        return Views.CLIENT_CONTRACTS;
    }

    /**
     * Détail d'un contrat du client (404 si le contrat n'est pas le sien), avec un résumé
     * de ses paiements (prochaine échéance, dernier paiement) et de ses sinistres.
     */
    @GetMapping(value = "/client/contracts", params = "id")
    public String detail(@AuthenticationPrincipal SessionUser me, @RequestParam("id") String id, Model model) {
        Contract contract = contractService.get(me, Ids.required(id));
        List<Payment> payments = paymentService.visible(me, contract.getId());
        List<Claim> claims = claimService.listFor(me).stream()
                .filter(c -> c.getContract().getId().equals(contract.getId()))
                .toList();
        model.addAttribute("contract", contract);
        model.addAttribute("paymentSummary", paymentService.summary(payments)); // nextDue = prochaine échéance
        model.addAttribute("lastPayment", payments.stream()
                .filter(p -> p.getStatus() == PaymentStatus.EFFECTUE && p.getPaymentDate() != null)
                .max(Comparator.comparing(Payment::getPaymentDate))
                .orElse(null));
        model.addAttribute("openClaims", claims.stream().filter(c -> c.getStatus().isOpen()).toList());
        model.addAttribute("claimCount", claims.size());
        return Views.CLIENT_CONTRACT;
    }

    /** Page « Mes garanties ». */
    @GetMapping("/client/guarantees")
    public String guarantees(@AuthenticationPrincipal SessionUser me, Model model) {
        model.addAttribute("contracts", contractService.listOwnWithGuarantees(me));
        return Views.CLIENT_GUARANTEES;
    }
}
