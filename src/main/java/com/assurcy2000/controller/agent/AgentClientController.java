package com.assurcy2000.controller.agent;

import com.assurcy2000.dto.SessionUser;
import com.assurcy2000.model.User;
import com.assurcy2000.security.UserSession;
import com.assurcy2000.service.ClientService;
import com.assurcy2000.service.UserService;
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

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Clients vus par l'agent (remplace {@code AgentClientsServlet}).
 * <ul>
 *   <li>{@code GET  /agent/clients?q=...} : recherche de clients, avec leur nombre de contrats ;</li>
 *   <li>{@code GET  /agent/clients?id=5} : la même page, avec la fiche du client (contrats, sinistres) ;</li>
 *   <li>{@code POST /agent/clients} avec {@code action=name} : corriger le nom d'un client.</li>
 * </ul>
 */
@Controller
@RequestMapping("/agent/clients")
public class AgentClientController {

    private final ClientService clientService;
    private final UserService userService;

    public AgentClientController(ClientService clientService, UserService userService) {
        this.clientService = clientService;
        this.userService = userService;
    }

    /**
     * @param q  mot-clé de recherche
     * @param id client dont on affiche la fiche (facultatif ; 404 si ce n'est pas un client)
     */
    @GetMapping
    public String show(@AuthenticationPrincipal SessionUser me,
                       @RequestParam(name = "q", required = false) String q,
                       @RequestParam(name = "id", required = false) String id,
                       Model model) {
        return showPage(me, q, id, model);
    }

    /**
     * Corrige le nom d'un client.
     * <ol>
     *   <li>le contrôleur vérifie le prénom et le nom ;</li>
     *   <li>le service vérifie les droits (agent : clients seulement, pas soi-même).</li>
     * </ol>
     * En cas d'erreur, la page est réaffichée en 400 ; la saisie revient via {@code param.firstName} / {@code param.lastName}.
     */
    @PostMapping
    public String updateName(@AuthenticationPrincipal SessionUser me, @RequestParam Map<String, String> params,
                             Model model, HttpServletRequest request, HttpServletResponse response) {
        Long id = Ids.required(params.get("id"));
        String q = Strings.trimToEmpty(params.get("q"));
        Map<String, String> errors = new LinkedHashMap<>();

        if (!"name".equals(Strings.trimToEmpty(params.get("action")))) {
            errors.put("action", "Action inconnue.");
        } else {
            String firstName = Validation.firstName(Strings.trimToEmpty(params.get("firstName")), errors);
            String lastName = Validation.lastName(Strings.trimToEmpty(params.get("lastName")), errors);
            if (errors.isEmpty()) {
                try {
                    User updated = userService.updateName(me, id, firstName, lastName);
                    UserSession.success(request,
                            "Nom corrigé : " + updated.getFirstName() + " " + updated.getLastName() + ".");
                    return "redirect:/agent/clients?id=" + id
                            + (q.isEmpty() ? "" : "&q=" + URLEncoder.encode(q, StandardCharsets.UTF_8));
                } catch (ValidationException e) {
                    errors.putAll(e.getErrors());
                }
            }
        }
        model.addAttribute(FormView.ERRORS, errors);
        response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
        return showPage(me, q, params.get("id"), model);
    }

    private String showPage(SessionUser me, String q, String id, Model model) {
        model.addAttribute("clients", clientService.search(me, Strings.trimToEmpty(q)));
        Long clientId = Ids.optional(id);
        if (clientId != null) model.addAttribute("selection", clientService.getDetail(me, clientId));
        return Views.AGENT_CLIENTS;
    }
}
