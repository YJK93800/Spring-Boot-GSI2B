package com.assurcy2000.controller.agent;

import com.assurcy2000.dto.SessionUser;
import com.assurcy2000.dto.request.ContractSearchRequest;
import com.assurcy2000.model.enums.ContractStatus;
import com.assurcy2000.service.ContractService;
import com.assurcy2000.util.Ids;
import com.assurcy2000.util.Strings;
import com.assurcy2000.util.Views;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * Liste, recherche et détail des contrats pour l'agent et l'administrateur
 * (remplace {@code AgentContractsServlet}).
 * <ul>
 *   <li>{@code GET /agent/contracts?q=...&status=...&type=...} : recherche ;</li>
 *   <li>{@code GET /agent/contracts?id=12} : détail d'un contrat (404 s'il n'existe pas).</li>
 * </ul>
 * {@code /admin/contracts} affiche les mêmes pages.
 */
@Controller
@RequestMapping({"/agent/contracts", "/admin/contracts"})
public class AgentContractController {

    private final ContractService contractService;

    public AgentContractController(ContractService contractService) {
        this.contractService = contractService;
    }

    /** Détail d'un contrat, avec le contrat qui le renouvelle s'il y en a un. */
    @GetMapping(params = "id")
    public String detail(@AuthenticationPrincipal SessionUser me, @RequestParam("id") String id, Model model) {
        Long contractId = Ids.optional(id);
        if (contractId == null) return list(me, null, null, null, model); // ?id= vide : la liste, comme avant
        model.addAttribute("contract", contractService.get(me, contractId));
        model.addAttribute("renewal", contractService.findRenewal(me, contractId).orElse(null));
        return Views.AGENT_CONTRACT_DETAIL;
    }

    /**
     * Recherche. Un filtre vide ou invalide est simplement ignoré.
     *
     * @param q      mot-clé (numéro, nom, prénom ou email du client)
     * @param status statut
     * @param type   identifiant du type d'assurance
     */
    @GetMapping
    public String list(@AuthenticationPrincipal SessionUser me,
                       @RequestParam(name = "q", required = false) String q,
                       @RequestParam(name = "status", required = false) String status,
                       @RequestParam(name = "type", required = false) String type,
                       Model model) {
        ContractSearchRequest criteria = new ContractSearchRequest(
                Strings.trimToEmpty(q),
                Ids.optionalEnum(status, ContractStatus.class),
                parseLongOrNull(type));
        model.addAttribute("contracts", contractService.search(me, criteria));
        model.addAttribute("statuses", ContractStatus.values());
        model.addAttribute("insuranceTypes", contractService.insuranceTypes(me, false));
        return Views.AGENT_CONTRACTS;
    }

    /** Filtre facultatif : une valeur invalide est ignorée (comme {@code RequestParams.optionalLong}). */
    private static Long parseLongOrNull(String raw) {
        try {
            return Long.valueOf(Strings.trimToEmpty(raw));
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
