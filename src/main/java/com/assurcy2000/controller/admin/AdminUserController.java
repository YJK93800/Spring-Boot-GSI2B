package com.assurcy2000.controller.admin;

import com.assurcy2000.dto.SessionUser;
import com.assurcy2000.model.Role;
import com.assurcy2000.model.User;
import com.assurcy2000.security.UserSession;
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

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * Gestion des comptes par l'administrateur (remplace {@code AdminUsersServlet} et {@code AdminUserEditServlet}).
 * <ul>
 *   <li>{@code GET  /admin/users} : liste des comptes ;</li>
 *   <li>{@code POST /admin/users} avec {@code action=active} ({@code value=true|false}) ou
 *       {@code action=role} ({@code role=CLIENT|AGENT|ADMIN}) ;</li>
 *   <li>{@code GET  /admin/users/edit?id=3} : formulaire de correction du nom ;</li>
 *   <li>{@code POST /admin/users/edit} : enregistrer le nom corrigé.</li>
 * </ul>
 * L'accès à {@code /admin/**} est réservé à l'administrateur par {@code AccessRules} ; {@code UserService}
 * revérifie le droit {@code USER_MANAGE}.
 */
@Controller
@RequestMapping("/admin/users")
public class AdminUserController {

    private static final Set<String> ROLES = Set.of(Role.CLIENT, Role.AGENT, Role.ADMIN);

    private final UserService userService;

    public AdminUserController(UserService userService) {
        this.userService = userService;
    }

    // ---------------------------------------------------------------- liste, activation, rôle

    @GetMapping
    public String list(@AuthenticationPrincipal SessionUser me, Model model) {
        return showList(me, model);
    }

    /**
     * Active / désactive un compte, ou change son rôle. Les saisies sont vérifiées ici avant l'appel
     * au service ; en cas d'erreur, la liste est réaffichée en 400 avec le message.
     *
     * @param params champs du formulaire : {@code id}, {@code action}, puis {@code value} ou {@code role}
     */
    @PostMapping
    public String update(@AuthenticationPrincipal SessionUser me, @RequestParam Map<String, String> params,
                         Model model, HttpServletResponse response) {
        try {
            Long id = Ids.required(params.get("id"));
            switch (Strings.trimToEmpty(params.get("action"))) {
                case "active" -> {
                    // Vérification de la saisie : uniquement true ou false
                    String value = Strings.trimToEmpty(params.get("value"));
                    if (!value.equals("true") && !value.equals("false")) {
                        throw new ValidationException(Map.of("value", "Valeur invalide."));
                    }
                    userService.setActive(me, id, Boolean.parseBoolean(value));
                }
                case "role" -> {
                    // Vérification de la saisie : un des trois rôles
                    String role = Strings.trimToEmpty(params.get("role"));
                    if (!ROLES.contains(role)) throw new ValidationException(Map.of("role", "Rôle inconnu."));
                    userService.changeRole(me, id, role);
                }
                default -> throw new ValidationException(Map.of("action", "Action inconnue."));
            }
            return "redirect:/admin/users";
        } catch (ValidationException e) {
            model.addAttribute(FormView.ERRORS, e.getErrors());
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return showList(me, model);
        }
    }

    // ---------------------------------------------------------------- correction du nom

    /**
     * Formulaire de correction du nom. Son propre compte se modifie depuis le profil.
     */
    @GetMapping("/edit")
    public String editForm(@AuthenticationPrincipal SessionUser me, @RequestParam(name = "id", required = false) String id,
                           Model model) {
        Long userId = Ids.required(id);
        if (userId.equals(me.id())) return "redirect:/profile";
        model.addAttribute("target", userService.getById(me, userId)); // 404 si introuvable
        return Views.ADMIN_USER_EDIT;
    }

    /**
     * Enregistre le nom corrigé.
     * <ol>
     *   <li>le contrôleur vérifie le prénom et le nom ;</li>
     *   <li>le service vérifie les droits (admin, pas soi-même).</li>
     * </ol>
     */
    @PostMapping("/edit")
    public String editName(@AuthenticationPrincipal SessionUser me, @RequestParam Map<String, String> params,
                           Model model, HttpServletRequest request, HttpServletResponse response) {
        Long id = Ids.required(params.get("id"));

        Map<String, String> errors = new LinkedHashMap<>();
        String firstName = Validation.firstName(Strings.trimToEmpty(params.get("firstName")), errors);
        String lastName = Validation.lastName(Strings.trimToEmpty(params.get("lastName")), errors);

        if (errors.isEmpty()) {
            try {
                User updated = userService.updateName(me, id, firstName, lastName);
                UserSession.success(request,
                        "Nom corrigé : " + updated.getFirstName() + " " + updated.getLastName() + ".");
                return "redirect:/admin/users";
            } catch (ValidationException e) {
                errors.putAll(e.getErrors());
            }
        }
        model.addAttribute(FormView.ERRORS, errors);
        response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
        model.addAttribute("target", userService.getById(me, id));
        return Views.ADMIN_USER_EDIT; // la saisie est réaffichée via param.firstName / param.lastName
    }

    private String showList(SessionUser me, Model model) {
        model.addAttribute("users", userService.listAll(me));
        return Views.ADMIN_USERS;
    }
}
