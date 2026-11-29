package com.assurcy2000.controller.client;

import com.assurcy2000.dto.PaymentFilter;
import com.assurcy2000.dto.SessionUser;
import com.assurcy2000.model.Payment;
import com.assurcy2000.service.PaymentService;
import com.assurcy2000.util.Ids;
import com.assurcy2000.util.Strings;
import com.assurcy2000.util.Views;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;

/**
 * Paiements du client connecté (remplace {@code ClientPaymentsServlet}) :
 * {@code GET /client/payments?filter=...&contractId=...}, avec onglets et résumé.
 */
@Controller
public class ClientPaymentController {

    private final PaymentService paymentService;

    public ClientPaymentController(PaymentService paymentService) {
        this.paymentService = paymentService;
    }

    /**
     * @param contractId un de ses contrats (404 si ce n'est pas le sien), ou absent pour tous ses paiements
     * @param filter     onglet ({@code null} ou inconnu = historique)
     */
    @GetMapping("/client/payments")
    public String payments(@AuthenticationPrincipal SessionUser me,
                           @RequestParam(name = "contractId", required = false) String contractId,
                           @RequestParam(name = "filter", required = false) String filter,
                           Model model) {
        Long id = Ids.optional(contractId);
        PaymentFilter selected = PaymentFilter.fromParam(Strings.trimToEmpty(filter));
        List<Payment> all = paymentService.visible(me, id);
        model.addAttribute("payments", paymentService.filter(all, selected, null));
        model.addAttribute("summary", paymentService.summary(all));
        model.addAttribute("filters", PaymentFilter.values());
        model.addAttribute("filter", selected);
        model.addAttribute("contractId", id);
        model.addAttribute("today", paymentService.today());
        return Views.CLIENT_PAYMENTS;
    }
}
