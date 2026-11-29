package com.assurcy2000.controller.auth;

import com.assurcy2000.dto.SessionUser;
import com.assurcy2000.util.Views;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * Affichage de la page de connexion (remplace {@code LoginServlet.doGet}).
 * <p>
 * L'envoi du formulaire ({@code POST /login}) n'est pas traité ici mais par Spring Security :
 * voir {@code SecurityConfig}, {@code AppAuthenticationProvider}, {@code LoginSuccessHandler}
 * et {@code LoginFailureHandler}. La déconnexion ({@code POST /logout}) aussi.
 */
@Controller
public class LoginController {

    /**
     * @param me utilisateur connecté, ou {@code null} pour un visiteur
     * @return la page de connexion, ou l'accueil du rôle si l'utilisateur est déjà connecté
     */
    @GetMapping("/login")
    public String loginPage(@AuthenticationPrincipal SessionUser me) {
        if (me != null) return "redirect:" + me.homePath();
        return Views.LOGIN;
    }
}
