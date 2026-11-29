package com.assurcy2000.controller.agent;

import com.assurcy2000.dto.SessionUser;
import com.assurcy2000.model.Contract;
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
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Actions de statut sur un contrat (remplace {@code ContractActionServlet}).
 * <ul>
 *   <li>{@code POST /agent/contracts/action} avec {@code contractId} et {@code action} =
 *       {@code activate}, {@code suspend} ou {@code renew} (boutons de la liste) ;</li>
 *   <li>{@code GET  /agent/contracts/terminate?id=12} : page de confirmation de la résiliation ;</li>
 *   <li>{@code POST /agent/contracts/terminate} : résilier (date + motif).</li>
 * </ul>
 */
@Controller
public class ContractActionController {

    private final ContractService contractService;

    public ContractActionController(ContractService contractService) {
        this.contractService = contractService;
    }

    /**
     * Bouton de la liste. Le résultat (réussite ou erreur) est affiché en message sur la liste.
     * Après un renouvellement, on ouvre le formulaire du nouveau contrat pour ajuster prime et garanties.
     */
    @PostMapping("/agent/contracts/action")
    public String action(@AuthenticationPrincipal SessionUser me, @RequestParam Map<String, String> params,
                         HttpServletRequest request) {
        Long id = Ids.required(params.get("contractId"));
        try {
            switch (Strings.trimToEmpty(params.get("action"))) {
                case "activate" -> {
                    Contract c = contractService.activate(me, id);
                    UserSession.success(request, "Contrat " + c.getNumber() + " activé.");
                }
                case "suspend" -> {
                    Contract c = contractService.suspend(me, id);
                    UserSession.success(request, "Contrat " + c.getNumber() + " suspendu.");
                }
                case "renew" -> {
                    Contract c = contractService.renew(me, id);
                    UserSession.success(request, "Contrat " + c.getNumber() + " créé en renouvellement de "
                            + c.getPreviousContract().getNumber() + " (en attente). Vérifiez la prime avant de l'activer.");
                    return "redirect:/agent/contracts/edit?id=" + c.getId(); // l'agent ajuste prime / garanties
                }
                default -> throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Action inconnue.");
            }
        } catch (ValidationException e) {
            UserSession.error(request, String.join(" ", e.getErrors().values()));
        }
        return "redirect:/agent/contracts";
    }

    /** Page de confirmation de la résiliation (renvoie vers la liste si le contrat n'est plus en cours). */
    @GetMapping("/agent/contracts/terminate")
    public String terminateForm(@AuthenticationPrincipal SessionUser me,
                                @RequestParam(name = "id", required = false) String id,
                                Model model, HttpServletRequest request) {
        Contract contract = contractService.get(me, Ids.required(id));
        if (!contract.getStatus().isInForce()) {
            UserSession.error(request, "Le contrat " + contract.getNumber() + " est déjà résilié ou expiré.");
            return "redirect:/agent/contracts";
        }
        return showTerminateForm(contract, model);
    }

    /**
     * Résilie le contrat.
     * <ol>
     *   <li>le contrôleur vérifie la date et le motif ;</li>
     *   <li>le service vérifie le statut et la période du contrat.</li>
     * </ol>
     */
    @PostMapping("/agent/contracts/terminate")
    public String terminate(@AuthenticationPrincipal SessionUser me, @RequestParam Map<String, String> params,
                            Model model, HttpServletRequest request, HttpServletResponse response) {
        Long id = Ids.required(params.get("id"));
        Map<String, String> errors = new LinkedHashMap<>();
        LocalDate date = Validation.requiredDate(Strings.trimToEmpty(params.get("terminationDate")),
                "terminationDate", "La date de résiliation", errors);
        String reason = Validation.terminationReason(Strings.trimToEmpty(params.get("terminationReason")), errors);

        if (errors.isEmpty()) {
            try {
                Contract c = contractService.terminate(me, id, date, reason);
                UserSession.success(request, "Contrat " + c.getNumber() + " résilié.");
                return "redirect:/agent/contracts";
            } catch (ValidationException e) {
                errors.putAll(e.getErrors());
            }
        }
        model.addAttribute(FormView.ERRORS, errors);
        response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
        return showTerminateForm(contractService.get(me, id), model);
    }

    /** Date proposée : aujourd'hui, ramenée dans la période du contrat. */
    private static String showTerminateForm(Contract contract, Model model) {
        LocalDate suggested = LocalDate.now();
        if (suggested.isBefore(contract.getStartDate())) suggested = contract.getStartDate();
        if (suggested.isAfter(contract.getEndDate())) suggested = contract.getEndDate();
        model.addAttribute("contract", contract);
        model.addAttribute("defaultTerminationDate", suggested);
        return Views.AGENT_CONTRACT_TERMINATE;
    }
}
