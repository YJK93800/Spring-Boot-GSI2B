package com.assurcy2000.controller.agent;

import com.assurcy2000.controller.AttachmentDownload;
import com.assurcy2000.dto.SessionUser;
import com.assurcy2000.model.ClaimAttachment;
import com.assurcy2000.model.enums.ClaimStatus;
import com.assurcy2000.service.ClaimService;
import com.assurcy2000.service.exceptions.ValidationException;
import com.assurcy2000.util.FormView;
import com.assurcy2000.util.Ids;
import com.assurcy2000.util.Strings;
import com.assurcy2000.util.Validation;
import com.assurcy2000.util.Views;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.io.IOException;
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Traitement des sinistres par l'agent, et consultation par l'administrateur
 * (remplace {@code AgentClaimsServlet}). Mêmes URL qu'avant :
 * <ul>
 *   <li>{@code GET  /agent/claims?q=...&status=...} : liste, recherche et onglets par statut ;</li>
 *   <li>{@code GET  /agent/claims?id=3} : détail (historique, commentaires internes, pièces) ;</li>
 *   <li>{@code GET  /agent/claims?attachment=7} : ouvrir une pièce justificative ;</li>
 *   <li>{@code POST /agent/claims} avec {@code action} = {@code status}, {@code indemnify} ou {@code comment}.</li>
 * </ul>
 * {@code /admin/claims} affiche la même page (l'administrateur lit tout mais ne modifie rien :
 * {@code Policy} refuse ses POST avec un 403).
 */
@Controller
@RequestMapping({"/agent/claims", "/admin/claims"})
public class AgentClaimController {

    private final ClaimService claimService;

    public AgentClaimController(ClaimService claimService) {
        this.claimService = claimService;
    }

    // ---------------------------------------------------------------- GET

    /**
     * Liste des sinistres.
     *
     * @param q      mot-clé (numéro du sinistre ou du contrat, nom du client)
     * @param status onglet choisi ({@code null} ou inconnu = « Tous »)
     */
    @GetMapping
    public String list(@AuthenticationPrincipal SessionUser me,
                       @RequestParam(name = "q", required = false) String q,
                       @RequestParam(name = "status", required = false) String status,
                       Model model) {
        model.addAttribute("result", claimService.search(me, Strings.trimToEmpty(q),
                Ids.optionalEnum(status, ClaimStatus.class)));
        model.addAttribute("statuses", ClaimStatus.values());
        return Views.AGENT_CLAIMS;
    }

    /** Détail d'un sinistre. */
    @GetMapping(params = {"id", "!attachment"})
    public String detail(@AuthenticationPrincipal SessionUser me, @RequestParam("id") String id, Model model) {
        return showDetail(me, Ids.required(id), model);
    }

    /** Ouverture d'une pièce justificative. */
    @GetMapping(params = "attachment")
    public void download(@AuthenticationPrincipal SessionUser me, @RequestParam("attachment") String attachment,
                         HttpServletResponse response) throws IOException {
        ClaimAttachment file = claimService.attachment(me, Ids.required(attachment));
        AttachmentDownload.send(response, file, claimService.fileOf(file));
    }

    // ---------------------------------------------------------------- POST

    /**
     * Action de l'agent sur un sinistre. En cas de succès, redirection vers le détail ;
     * sinon le détail est réaffiché en 400 avec les erreurs.
     *
     * @param params champs du formulaire : {@code id}, {@code action}, et selon l'action
     *               {@code status}, {@code amount} ou {@code content}
     */
    @PostMapping
    public String post(@AuthenticationPrincipal SessionUser me, @RequestParam Map<String, String> params,
                       Model model, HttpServletResponse response) {
        Long id = Ids.required(params.get("id"));
        Map<String, String> errors = new LinkedHashMap<>();
        String anchor; // partie de la page où revenir après l'action
        try {
            anchor = switch (Strings.trimToEmpty(params.get("action"))) {
                case "status" -> changeStatus(me, id, params, errors);
                case "indemnify" -> indemnify(me, id, params, errors);
                case "comment" -> addComment(me, id, params, errors);
                default -> {
                    errors.put("action", "Action inconnue.");
                    yield null;
                }
            };
        } catch (ValidationException e) {
            errors.putAll(e.getErrors());
            anchor = null;
        }
        if (errors.isEmpty()) {
            return "redirect:/agent/claims?id=" + id + anchor;
        }
        model.addAttribute(FormView.ERRORS, errors);
        response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
        return showDetail(me, id, model);
    }

    // Chaque action renvoie l'ancre de retour, ou null sans appeler le service si la saisie est invalide.

    private String changeStatus(SessionUser me, Long id, Map<String, String> params, Map<String, String> errors) {
        ClaimStatus status = Ids.optionalEnum(params.get("status"), ClaimStatus.class);
        if (status == null) {
            errors.put("status", "Choisissez le nouveau statut.");
            return null;
        }
        claimService.changeStatus(me, id, status);
        return "";
    }

    private String indemnify(SessionUser me, Long id, Map<String, String> params, Map<String, String> errors) {
        BigDecimal amount = Validation.amount(Strings.trimToEmpty(params.get("amount")), "amount", "Le montant",
                Validation.CLAIM_AMOUNT_MAX, true, errors);
        if (amount == null) return null;
        claimService.indemnify(me, id, amount);
        return "";
    }

    private String addComment(SessionUser me, Long id, Map<String, String> params, Map<String, String> errors) {
        String content = Validation.comment(Strings.trimToEmpty(params.get("content")), errors);
        if (errors.containsKey("content")) return null;
        claimService.addComment(me, id, content);
        return "#comments";
    }

    // ---------------------------------------------------------------- vue

    private String showDetail(SessionUser me, Long id, Model model) {
        model.addAttribute("claim", claimService.get(me, id));
        model.addAttribute("history", claimService.history(me, id));
        model.addAttribute("comments", claimService.comments(me, id));
        model.addAttribute("attachments", claimService.attachments(me, id));
        return Views.AGENT_CLAIMS;
    }
}
