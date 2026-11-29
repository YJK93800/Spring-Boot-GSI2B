package com.assurcy2000.controller.client;

import com.assurcy2000.dto.SessionUser;
import com.assurcy2000.service.ClientDashboardService;
import com.assurcy2000.util.Views;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * Tableau de bord du client, page d'arrivée après la connexion (remplace {@code ClientDashboardServlet}).
 */
@Controller
public class ClientDashboardController {

    private final ClientDashboardService dashboardService;

    public ClientDashboardController(ClientDashboardService dashboardService) {
        this.dashboardService = dashboardService;
    }

    @GetMapping("/client/dashboard")
    public String dashboard(@AuthenticationPrincipal SessionUser me, Model model) {
        // Record lu tel quel par la JSP : ${dashboard.lastClaim}…
        model.addAttribute("dashboard", dashboardService.forClient(me));
        return Views.CLIENT_DASHBOARD;
    }
}
