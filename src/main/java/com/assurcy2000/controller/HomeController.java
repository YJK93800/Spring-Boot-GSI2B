package com.assurcy2000.controller;

import com.assurcy2000.dto.SessionUser;
import com.assurcy2000.security.Policy;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * Racine du site ({@code /AssurCY2000/}) : renvoie vers l'accueil du rôle.
 * Remplace {@code HomeServlet} et {@code index.jsp}.
 * <p>
 * Un visiteur non connecté n'arrive jamais ici : Spring Security le redirige d'abord vers {@code /login}.
 */
@Controller
public class HomeController {

    @GetMapping("/")
    public String home(@AuthenticationPrincipal SessionUser me) {
        return "redirect:" + Policy.requireLoggedIn(me).homePath();
    }
}
