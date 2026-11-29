package com.assurcy2000.controller.client;

import com.assurcy2000.dto.SessionUser;
import com.assurcy2000.service.HistoryService;
import com.assurcy2000.util.Views;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * Historique des demandes du client et conversation avec l'assistant (remplace {@code ClientHistoryServlet}).
 */
@Controller
public class ClientHistoryController {

    private final HistoryService historyService;

    public ClientHistoryController(HistoryService historyService) {
        this.historyService = historyService;
    }

    @GetMapping("/client/history")
    public String history(@AuthenticationPrincipal SessionUser me, Model model) {
        model.addAttribute("conversation", historyService.conversation(me));
        model.addAttribute("requests", historyService.requests(me));
        return Views.CLIENT_HISTORY;
    }
}
