package com.assurcy2000.controller.agent;

import com.assurcy2000.dto.SessionUser;
import com.assurcy2000.dto.request.CreateContractRequest;
import com.assurcy2000.model.Contract;
import com.assurcy2000.model.enums.ContractStatus;
import com.assurcy2000.security.UserSession;
import com.assurcy2000.service.ContractService;
import com.assurcy2000.service.exceptions.ValidationException;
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

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * Création et modification d'un contrat par l'agent (remplace {@code ContractFormServlet}).
 * <ul>
 *   <li>{@code GET  /agent/contracts/edit} : formulaire vide (nouveau contrat) ;</li>
 *   <li>{@code GET  /agent/contracts/edit?id=12} : formulaire du contrat 12 (404 s'il n'existe pas) ;</li>
 *   <li>{@code POST /agent/contracts/edit} (avec ou sans {@code id}) : enregistrer.</li>
 * </ul>
 */
@Controller
@RequestMapping("/agent/contracts/edit")
public class ContractFormController {

    private final ContractService contractService;

    public ContractFormController(ContractService contractService) {
        this.contractService = contractService;
    }

    @GetMapping
    public String form(@AuthenticationPrincipal SessionUser me,
                       @RequestParam(name = "id", required = false) String id, Model model) {
        Long contractId = Ids.optional(id);
        Contract contract = contractId == null ? null : contractService.get(me, contractId); // 404 si introuvable
        return showForm(me, contract, model);
    }

    /**
     * Enregistre le contrat.
     * <ol>
     *   <li>le contrôleur vérifie le format des saisies (consigne, section 4) ;</li>
     *   <li>le service vérifie ce qui demande la base (client, type, garanties du type, règles de modification).</li>
     * </ol>
     * En cas d'erreur, le formulaire est réaffiché en 400 ; la JSP réaffiche la saisie via {@code param.xxx}.
     *
     * @param params       champs simples du formulaire
     * @param guaranteeIds garanties cochées (plusieurs valeurs pour le même nom de champ)
     */
    @PostMapping
    public String save(@AuthenticationPrincipal SessionUser me,
                       @RequestParam Map<String, String> params,
                       @RequestParam(name = "guaranteeIds", required = false) String[] guaranteeIds,
                       Model model, HttpServletRequest request, HttpServletResponse response) {
        Long id = Ids.optional(params.get("id"));
        Contract existing = id == null ? null : contractService.get(me, id); // 404 si introuvable

        Map<String, String> errors = new LinkedHashMap<>();
        CreateContractRequest form = readForm(params, guaranteeIds, errors);

        if (errors.isEmpty()) {
            try {
                if (existing == null) {
                    Contract created = contractService.create(me, form);
                    UserSession.success(request, "Contrat " + created.getNumber() + " créé (en attente).");
                } else {
                    Contract updated = contractService.update(me, id, form);
                    UserSession.success(request, "Contrat " + updated.getNumber() + " modifié.");
                }
                return "redirect:/agent/contracts";
            } catch (ValidationException e) {
                errors.putAll(e.getErrors());
            }
        }
        model.addAttribute(FormView.ERRORS, errors);
        response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
        return showForm(me, existing, model);
    }

    /** Vérifie et convertit les saisies ; les erreurs sont ajoutées à {@code errors}. */
    private static CreateContractRequest readForm(Map<String, String> params, String[] guaranteeIds,
                                                  Map<String, String> errors) {
        Long clientId = Validation.requiredId(trimmed(params, "clientId"), "clientId",
                "Choisissez un client.", errors);
        Long typeId = Validation.requiredId(trimmed(params, "insuranceTypeId"), "insuranceTypeId",
                "Choisissez un type d'assurance.", errors);
        LocalDate start = Validation.requiredDate(trimmed(params, "startDate"), "startDate", "La date de début", errors);
        LocalDate end = Validation.requiredDate(trimmed(params, "endDate"), "endDate", "La date de fin", errors);
        if (start != null && end != null && !end.isAfter(start)) {
            errors.put("endDate", "La date de fin doit être après la date de début.");
        }
        // facultative : vide = prix de base du type (décidé par le service)
        BigDecimal premium = Validation.amount(trimmed(params, "premium"), "premium", "La prime",
                Validation.PREMIUM_MAX, false, errors);
        Set<Long> ids = Validation.ids(guaranteeIds, "guaranteeIds", "Garantie invalide.", errors);
        if (ids.isEmpty()) errors.putIfAbsent("guaranteeIds", "Choisissez au moins une garantie.");
        return new CreateContractRequest(clientId, typeId, start, end, premium, ids);
    }

    private String showForm(SessionUser me, Contract contract, Model model) {
        model.addAttribute("contract", contract);
        model.addAttribute("identityLocked", contract != null && contract.getStatus() != ContractStatus.EN_ATTENTE);
        model.addAttribute("clients", contractService.clientsForForm(me));
        model.addAttribute("insuranceTypes", contractService.insuranceTypes(me, true));
        model.addAttribute("guarantees", contractService.activeGuarantees(me));
        LocalDate today = LocalDate.now();
        model.addAttribute("defaultStartDate", today);
        model.addAttribute("defaultEndDate", today.plusYears(1).minusDays(1));
        return Views.AGENT_CONTRACT;
    }

    private static String trimmed(Map<String, String> params, String name) {
        return Strings.trimToEmpty(params.get(name));
    }
}
