package com.assurcy2000.controller.agent;

import com.assurcy2000.dto.SessionUser;
import com.assurcy2000.dto.request.GuaranteeRequest;
import com.assurcy2000.model.Guarantee;
import com.assurcy2000.security.UserSession;
import com.assurcy2000.service.GuaranteeService;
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

/**
 * Catalogue des garanties de l'agent (remplace {@code AgentGuaranteesServlet}).
 * <ul>
 *   <li>{@code GET  /agent/guarantees} : liste et formulaire de création ;</li>
 *   <li>{@code GET  /agent/guarantees?id=4} : liste et formulaire de modification de la garantie 4 ;</li>
 *   <li>{@code POST /agent/guarantees} : enregistrer (création sans {@code id}, modification avec) ;</li>
 *   <li>{@code POST /agent/guarantees} avec {@code action=delete} et {@code id} : supprimer.</li>
 * </ul>
 */
@Controller
@RequestMapping("/agent/guarantees")
public class AgentGuaranteeController {

    private final GuaranteeService guaranteeService;

    public AgentGuaranteeController(GuaranteeService guaranteeService) {
        this.guaranteeService = guaranteeService;
    }

    @GetMapping
    public String show(@AuthenticationPrincipal SessionUser me,
                       @RequestParam(name = "id", required = false) String id, Model model) {
        return showPage(me, Ids.optional(id), model);
    }

    @PostMapping
    public String post(@AuthenticationPrincipal SessionUser me, @RequestParam Map<String, String> params,
                       Model model, HttpServletRequest request, HttpServletResponse response) {
        if ("delete".equals(Strings.trimToEmpty(params.get("action")))) {
            return delete(me, Ids.required(params.get("id")), request);
        }
        return save(me, params, model, request, response);
    }

    /**
     * Création ou modification.
     * <ol>
     *   <li>le contrôleur vérifie le format des champs ;</li>
     *   <li>le service vérifie le nom unique et franchise ≤ plafond.</li>
     * </ol>
     */
    private String save(SessionUser me, Map<String, String> params, Model model,
                        HttpServletRequest request, HttpServletResponse response) {
        Long id = Ids.optional(params.get("id"));

        Map<String, String> errors = new LinkedHashMap<>();
        String name = Validation.guaranteeName(trimmed(params, "name"), errors);
        String description = Validation.description(trimmed(params, "description"), errors);
        BigDecimal coverageLimit = Validation.amount(trimmed(params, "coverageLimit"),
                "coverageLimit", "Le plafond", Validation.GUARANTEE_AMOUNT_MAX, false, errors);
        BigDecimal deductible = Validation.amount(trimmed(params, "deductible"),
                "deductible", "La franchise", Validation.GUARANTEE_AMOUNT_MAX, false, errors);

        if (errors.isEmpty()) {
            GuaranteeRequest form = new GuaranteeRequest(name, description, coverageLimit, deductible);
            try {
                Guarantee g = id == null
                        ? guaranteeService.create(me, form)
                        : guaranteeService.update(me, id, form);
                UserSession.success(request, "Garantie « " + g.getName() + " » " + (id == null ? "créée." : "enregistrée."));
                return "redirect:/agent/guarantees";
            } catch (ValidationException e) {
                errors.putAll(e.getErrors());
            }
        }
        model.addAttribute(FormView.ERRORS, errors);
        response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
        return showPage(me, id, model);
    }

    /** Suppression : le résultat est affiché en message sur la liste. */
    private String delete(SessionUser me, Long id, HttpServletRequest request) {
        try {
            String name = guaranteeService.delete(me, id);
            UserSession.success(request, "Garantie « " + name + " » supprimée.");
        } catch (ValidationException e) {
            UserSession.error(request, e.firstMessage());
        }
        return "redirect:/agent/guarantees";
    }

    private String showPage(SessionUser me, Long id, Model model) {
        model.addAttribute("guarantees", guaranteeService.listForAgent(me));
        if (id != null) model.addAttribute("guarantee", guaranteeService.get(me, id)); // 404 si inconnue
        return Views.AGENT_GUARANTEES;
    }

    private static String trimmed(Map<String, String> params, String name) {
        return Strings.trimToEmpty(params.get(name));
    }
}
