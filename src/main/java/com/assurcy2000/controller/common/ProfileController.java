package com.assurcy2000.controller.common;

import com.assurcy2000.dto.SessionUser;
import com.assurcy2000.dto.request.UpdateProfileRequest;
import com.assurcy2000.model.User;
import com.assurcy2000.security.UserSession;
import com.assurcy2000.service.UserService;
import com.assurcy2000.service.exceptions.ValidationException;
import com.assurcy2000.util.FormView;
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
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Profil de l'utilisateur connecté, pour les trois rôles (remplace {@code ProfileServlet}).
 * <ul>
 *   <li>{@code GET  /profile} : coordonnées et formulaire de mot de passe ;</li>
 *   <li>{@code POST /profile} avec {@code action=details} : modifier email, date de naissance, téléphone, adresse ;</li>
 *   <li>{@code POST /profile} avec {@code action=password} : changer le mot de passe.</li>
 * </ul>
 */
@Controller
@RequestMapping("/profile")
public class ProfileController {

    private final UserService userService;

    public ProfileController(UserService userService) {
        this.userService = userService;
    }

    @GetMapping
    public String show(@AuthenticationPrincipal SessionUser me, Model model) {
        return showForm(me, model);
    }

    /**
     * Les deux formulaires de {@code common/profile.jsp} envoient un champ caché {@code action}.
     */
    @PostMapping
    public String post(@AuthenticationPrincipal SessionUser me, @RequestParam Map<String, String> params,
                       Model model, HttpServletRequest request, HttpServletResponse response) {
        return switch (Strings.trimToEmpty(params.get("action"))) {
            case "password" -> changePassword(me, params, model, request, response);
            case "details" -> updateDetails(me, params, model, request, response);
            default -> throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        };
    }

    private String changePassword(SessionUser me, Map<String, String> params, Model model,
                                  HttpServletRequest request, HttpServletResponse response) {
        // Noms des champs = attributs "name" des <ui:field> de profile.jsp (les erreurs s'affichent sous ces champs)
        // Mots de passe : jamais de trim
        String oldPassword = params.getOrDefault("oldPassword", "");
        String password = params.getOrDefault("password", "");
        String confirmation = params.getOrDefault("confirmation", "");

        Map<String, String> errors = new LinkedHashMap<>();
        if (oldPassword.isEmpty()) errors.put("oldPassword", "Le mot de passe actuel est obligatoire.");
        Validation.validatePassword(password, confirmation, "password", "confirmation", errors);
        if (errors.isEmpty()) {
            try {
                userService.changePassword(me, oldPassword, password);
                UserSession.success(request, "Votre mot de passe a été modifié.");
                return "redirect:/profile";
            } catch (ValidationException e) {
                errors.putAll(e.getErrors());
            }
        }
        reject(model, response, errors);
        return showForm(me, model);
    }

    private String updateDetails(SessionUser me, Map<String, String> params, Model model,
                                 HttpServletRequest request, HttpServletResponse response) {
        // 1. Vérification des saisies par le contrôleur ; on garde les valeurs nettoyées renvoyées par Validation
        Map<String, String> errors = new LinkedHashMap<>();
        UpdateProfileRequest form = new UpdateProfileRequest(
                Validation.email(Strings.trimToEmpty(params.get("email")), errors),
                Validation.birthDate(Strings.trimToEmpty(params.get("birthDate")), errors),
                Validation.phone(Strings.trimToEmpty(params.get("phone")), errors),
                Validation.address(Strings.trimToEmpty(params.get("address")), errors));

        // 2. Le service vérifie ce qui demande la base (email déjà utilisé par un autre compte)
        if (errors.isEmpty()) {
            try {
                User updated = userService.updateInfos(me, form);
                // 3. L'email est aussi gardé en session (SessionUser, lu par les JSP) : on le remet à jour
                UserSession.refresh(request, SessionUser.from(updated));
                UserSession.success(request, "Vos informations ont été mises à jour.");
                return "redirect:/profile";
            } catch (ValidationException e) {
                errors.putAll(e.getErrors());
            }
        }
        reject(model, response, errors); // les champs ressaisis sont réaffichés via param.xxx dans profile.jsp
        return showForm(me, model);
    }

    private String showForm(SessionUser me, Model model) {
        model.addAttribute("user", userService.getById(me, me.id()));
        return Views.PROFILE;
    }

    private static void reject(Model model, HttpServletResponse response, Map<String, String> errors) {
        model.addAttribute(FormView.ERRORS, errors);
        response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
    }
}
