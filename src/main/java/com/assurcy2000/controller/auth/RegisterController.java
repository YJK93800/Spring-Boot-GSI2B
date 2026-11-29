package com.assurcy2000.controller.auth;

import com.assurcy2000.dto.SessionUser;
import com.assurcy2000.dto.request.RegisterRequest;
import com.assurcy2000.security.UserSession;
import com.assurcy2000.service.AuthService;
import com.assurcy2000.service.exceptions.ValidationException;
import com.assurcy2000.util.FormView;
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

/**
 * Création d'un compte client (remplace {@code RegisterServlet}).
 * <p>
 * Les saisies sont vérifiées par le contrôleur ({@link Validation}) avant tout enregistrement ;
 * le service vérifie ensuite ce qui demande la base (email déjà utilisé).
 */
@Controller
@RequestMapping("/register")
public class RegisterController {

    private final AuthService authService;

    public RegisterController(AuthService authService) {
        this.authService = authService;
    }

    /**
     * Affiche le formulaire d'inscription, ou renvoie vers l'accueil si l'utilisateur est déjà connecté.
     */
    @GetMapping
    public String form(@AuthenticationPrincipal SessionUser me) {
        if (me != null) return "redirect:" + me.homePath();
        return Views.REGISTER;
    }

    /**
     * Traite le formulaire d'inscription.
     * <ol>
     *   <li>le contrôleur vérifie le format de chaque champ ;</li>
     *   <li>si tout est valide, le service crée le compte (et refuse un email déjà utilisé) ;</li>
     *   <li>en cas de succès, redirection vers {@code /login} avec un message de confirmation.</li>
     * </ol>
     * En cas d'erreur, le formulaire est réaffiché en 400 avec les messages sous chaque champ et les
     * valeurs déjà saisies, sauf les mots de passe.
     *
     * @param params champs du formulaire ({@code firstName}, {@code lastName}, {@code email}, {@code phone},
     *               {@code birthDate}, {@code address}, {@code password}, {@code confirmation})
     */
    @PostMapping
    public String register(@RequestParam Map<String, String> params, Model model,
                           HttpServletRequest request, HttpServletResponse response) {
        RegisterRequest form = new RegisterRequest(
                trimmed(params, "firstName"),
                trimmed(params, "lastName"),
                trimmed(params, "email"),
                trimmed(params, "phone"),
                trimmed(params, "birthDate"),
                trimmed(params, "address"),
                params.getOrDefault("password", ""),      // mot de passe : jamais de trim
                params.getOrDefault("confirmation", ""));

        // 1. Vérification des saisies par le contrôleur, avant tout enregistrement (consigne, section 4)
        Map<String, String> errors = validate(form);

        // 2. Si le format est bon, le service vérifie ce qui demande la base (email déjà utilisé)
        if (errors.isEmpty()) {
            try {
                authService.register(form);
                UserSession.success(request, "Compte créé. Vous pouvez vous connecter.");
                return "redirect:/login";
            } catch (ValidationException e) {
                errors.putAll(e.getErrors());
            }
        }

        // erreurs lues par <ui:field> sous chaque champ ; saisie réaffichée SANS les mots de passe
        model.addAttribute(FormView.ERRORS, errors);
        model.addAttribute("form", new RegisterRequest(
                form.firstName(), form.lastName(), form.email(), form.phone(),
                form.birthDate(), form.address(), "", ""));
        response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
        return Views.REGISTER;
    }

    private static String trimmed(Map<String, String> params, String name) {
        return Strings.trimToEmpty(params.get(name));
    }

    private static Map<String, String> validate(RegisterRequest form) {
        Map<String, String> errors = new LinkedHashMap<>();
        Validation.firstName(form.firstName(), errors);
        Validation.lastName(form.lastName(), errors);
        Validation.email(form.email(), errors);
        Validation.phone(form.phone(), errors);
        Validation.birthDate(form.birthDate(), errors);
        Validation.address(form.address(), errors);
        Validation.validatePassword(form.password(), form.passwordConfirm(), "password", "confirmation", errors);
        return errors;
    }
}
