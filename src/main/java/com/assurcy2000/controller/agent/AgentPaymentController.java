package com.assurcy2000.controller.agent;

import com.assurcy2000.dto.PaymentFilter;
import com.assurcy2000.dto.SessionUser;
import com.assurcy2000.model.Payment;
import com.assurcy2000.model.enums.PaymentMethod;
import com.assurcy2000.security.Permission;
import com.assurcy2000.security.Policy;
import com.assurcy2000.security.UserSession;
import com.assurcy2000.service.PaymentService;
import com.assurcy2000.service.exceptions.NotFoundException;
import com.assurcy2000.service.exceptions.ValidationException;
import com.assurcy2000.util.Formats;
import com.assurcy2000.util.FormView;
import com.assurcy2000.util.Ids;
import com.assurcy2000.util.Strings;
import com.assurcy2000.util.Validation;
import com.assurcy2000.util.Views;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Paiements vus par l'agent et l'administrateur (remplace {@code AgentPaymentsServlet}).
 * <ul>
 *   <li>{@code GET  /agent/payments?filter=...&q=...&contractId=...} : liste, onglets, recherche, résumé ;</li>
 *   <li>{@code GET  /agent/payments?pay=ID} : la même page, avec l'échéance ID pré-sélectionnée pour l'encaissement ;</li>
 *   <li>{@code POST /agent/payments} : encaisser une échéance (agent seulement).</li>
 * </ul>
 * {@code /admin/payments} affiche la même page, sans le formulaire d'encaissement.
 */
@Controller
@RequestMapping({"/agent/payments", "/admin/payments"})
public class AgentPaymentController {

    private final PaymentService paymentService;

    public AgentPaymentController(PaymentService paymentService) {
        this.paymentService = paymentService;
    }

    @GetMapping
    public String show(@AuthenticationPrincipal SessionUser me, @RequestParam Map<String, String> params, Model model) {
        return showPage(me, params, model);
    }

    /**
     * Encaissement d'une échéance.
     * <ol>
     *   <li>le contrôleur vérifie les saisies (échéance, mode, date) ;</li>
     *   <li>le service vérifie l'échéance (ni payée ni annulée) et la date (pas dans le futur).</li>
     * </ol>
     */
    @PostMapping
    public String pay(@AuthenticationPrincipal SessionUser me, @RequestParam Map<String, String> params,
                      Model model, HttpServletRequest request, HttpServletResponse response) {
        Map<String, String> errors = new LinkedHashMap<>();
        Long paymentId = Validation.requiredId(Strings.trimToEmpty(params.get("paymentId")), "paymentId",
                "Choisissez l'échéance à encaisser.", errors);
        PaymentMethod method = Ids.optionalEnum(params.get("paymentMethod"), PaymentMethod.class);
        if (method == null) errors.put("paymentMethod", "Choisissez le mode de paiement.");
        LocalDate date = Validation.requiredDate(Strings.trimToEmpty(params.get("paymentDate")), "paymentDate",
                "La date de paiement", errors);

        if (errors.isEmpty()) {
            try {
                Payment p = paymentService.markPaid(me, paymentId, method, date);
                UserSession.success(request, "Paiement de l'échéance du " + Formats.date(p.getDueDate())
                        + " enregistré pour " + p.getContract().getNumber() + ".");
                return "redirect:/agent/payments?filter=paid";
            } catch (ValidationException e) {
                errors.putAll(e.getErrors());
            }
        }
        model.addAttribute(FormView.ERRORS, errors);
        response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
        return showPage(me, params, model);
    }

    private String showPage(SessionUser me, Map<String, String> params, Model model) {
        Long contractId = Ids.optional(params.get("contractId"));
        PaymentFilter filter = PaymentFilter.fromParam(Strings.trimToEmpty(params.get("filter")));
        String q = Strings.trimToEmpty(params.get("q"));

        List<Payment> all = paymentService.visible(me, contractId);
        model.addAttribute("payments", paymentService.filter(all, filter, q));
        model.addAttribute("summary", paymentService.summary(all));
        model.addAttribute("filters", PaymentFilter.values());
        model.addAttribute("filter", filter);
        model.addAttribute("contractId", contractId);
        model.addAttribute("today", paymentService.today());

        boolean canWrite = Policy.can(me, Permission.PAYMENT_WRITE);
        model.addAttribute("canWrite", canWrite);
        if (canWrite) {
            List<Payment> payable = new ArrayList<>(paymentService.payable(me));
            // Échéance pré-sélectionnée : celle du POST en erreur, sinon ?pay=ID (bouton « Encaisser » d'une ligne).
            // Toujours proposée si elle est à payer, même due dans plus d'un mois.
            Long selected = optionalLong(params.get("paymentId"));
            if (selected == null) selected = optionalLong(params.get("pay"));
            Long wanted = selected;
            if (wanted != null && payable.stream().noneMatch(p -> p.getId().equals(wanted))) {
                try {
                    Payment p = paymentService.get(me, wanted);
                    if (p.getStatus().isUnpaid()) payable.add(0, p);
                } catch (NotFoundException ignored) {
                    // id inconnu : rien à pré-sélectionner
                }
            }
            model.addAttribute("payable", payable);
            model.addAttribute("selectedPaymentId", selected);
            model.addAttribute("paymentMethods", PaymentMethod.values());
        }
        return Views.AGENT_PAYMENTS;
    }

    /** Valeur facultative : un id invalide est ignoré (comme {@code RequestParams.optionalLong}). */
    private static Long optionalLong(String raw) {
        try {
            return Long.valueOf(Strings.trimToEmpty(raw));
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
