package com.assurcy2000.controller;

import com.assurcy2000.dto.SessionUser;
import com.assurcy2000.service.StatsService;
import com.assurcy2000.util.Views;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * Statistiques pour l'agent et l'administrateur (remplace {@code StatsServlet}).
 * {@code /admin/stats} est la page d'arrivée de l'administrateur après la connexion.
 */
@Controller
public class StatsController {

    private final StatsService statsService;

    public StatsController(StatsService statsService) {
        this.statsService = statsService;
    }

    @GetMapping({"/agent/stats", "/admin/stats"})
    public String stats(@AuthenticationPrincipal SessionUser me, Model model) {
        // Record lu tel quel par la JSP : ${stats.clientCount}…
        model.addAttribute("stats", statsService.dashboard(me));
        return Views.STATS;
    }
}
