package com.assurcy2000.controller.admin;

import com.assurcy2000.dto.SessionUser;
import com.assurcy2000.dto.request.InsuranceTypeRequest;
import com.assurcy2000.model.InsuranceType;
import com.assurcy2000.security.UserSession;
import com.assurcy2000.service.InsuranceTypeService;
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
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * Types d'assurance gérés par l'administrateur (remplace {@code AdminTypesServlet}).
 * <ul>
 *   <li>{@code GET  /admin/types} : liste et formulaire de création ;</li>
 *   <li>{@code GET  /admin/types?id=2} : liste et formulaire de modification du type 2 ;</li>
 *   <li>{@code POST /admin/types} : enregistrer (création sans {@code id}, modification avec) ;</li>
 *   <li>{@code POST /admin/types} avec {@code action=active} ({@code value=true|false}) : activer / désactiver ;</li>
 *   <li>{@code POST /admin/types} avec {@code action=delete} : supprimer.</li>
 * </ul>
 */
@Controller
@RequestMapping("/admin/types")
public class AdminInsuranceTypeController {

    private final InsuranceTypeService typeService;

    public AdminInsuranceTypeController(InsuranceTypeService typeService) {
        this.typeService = typeService;
    }

    @GetMapping
    public String show(@AuthenticationPrincipal SessionUser me,
                       @RequestParam(name = "id", required = false) String id, Model model) {
        return showPage(me, Ids.optional(id), model);
    }

    /**
     * @param params       champs simples du formulaire
     * @param guaranteeIds garanties cochées (plusieurs valeurs pour le même nom de champ)
     */
    @PostMapping
    public String post(@AuthenticationPrincipal SessionUser me,
                       @RequestParam Map<String, String> params,
                       @RequestParam(name = "guaranteeIds", required = false) String[] guaranteeIds,
                       Model model, HttpServletRequest request, HttpServletResponse response) {
        return switch (Strings.trimToEmpty(params.get("action"))) {
            case "active" -> setActive(me, params, request);
            case "delete" -> delete(me, params, request);
            default -> save(me, params, guaranteeIds, model, request, response);
        };
    }

    /**
     * Création ou modification.
     * <ol>
     *   <li>le contrôleur vérifie le format des champs ;</li>
     *   <li>le service vérifie le nom unique et que les garanties existent.</li>
     * </ol>
     */
    private String save(SessionUser me, Map<String, String> params, String[] guaranteeIdValues, Model model,
                        HttpServletRequest request, HttpServletResponse response) {
        Long id = Ids.optional(params.get("id"));

        Map<String, String> errors = new LinkedHashMap<>();
        String name = Validation.insuranceTypeName(trimmed(params, "name"), errors);
        String description = Validation.description(trimmed(params, "description"), errors);
        BigDecimal basePrice = Validation.amount(trimmed(params, "basePrice"),
                "basePrice", "Le prix de base", Validation.BASE_PRICE_MAX, true, errors);
        Set<Long> guaranteeIds = Validation.ids(guaranteeIdValues, "guaranteeIds", "Garantie invalide.", errors);

        if (errors.isEmpty()) {
            InsuranceTypeRequest form = new InsuranceTypeRequest(name, description, basePrice, guaranteeIds);
            try {
                InsuranceType t = id == null ? typeService.create(me, form) : typeService.update(me, id, form);
                UserSession.success(request, "Type « " + t.getName() + " » " + (id == null ? "créé." : "enregistré."));
                return "redirect:/admin/types";
            } catch (ValidationException e) {
                errors.putAll(e.getErrors());
            }
        }
        model.addAttribute(FormView.ERRORS, errors);
        response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
        return showPage(me, id, model);
    }

    private String setActive(SessionUser me, Map<String, String> params, HttpServletRequest request) {
        boolean active = Boolean.parseBoolean(trimmed(params, "value"));
        InsuranceType t = typeService.setActive(me, Ids.required(params.get("id")), active);
        UserSession.success(request, "Type « " + t.getName() + " » "
                + (active ? "activé." : "désactivé : il n'est plus proposé pour un nouveau contrat."));
        return "redirect:/admin/types";
    }

    private String delete(SessionUser me, Map<String, String> params, HttpServletRequest request) {
        try {
            String name = typeService.delete(me, Ids.required(params.get("id")));
            UserSession.success(request, "Type « " + name + " » supprimé.");
        } catch (ValidationException e) {
            UserSession.error(request, e.firstMessage());
        }
        return "redirect:/admin/types";
    }

    private String showPage(SessionUser me, Long id, Model model) {
        model.addAttribute("types", typeService.listForAdmin(me));
        model.addAttribute("guarantees", typeService.guaranteeChoices(me));
        if (id != null) model.addAttribute("type", typeService.get(me, id)); // 404 si inconnu
        return Views.ADMIN_TYPES;
    }

    private static String trimmed(Map<String, String> params, String name) {
        return Strings.trimToEmpty(params.get(name));
    }
}
