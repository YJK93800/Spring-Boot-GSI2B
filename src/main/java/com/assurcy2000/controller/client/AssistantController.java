package com.assurcy2000.controller.client;

import com.assurcy2000.ai.AiClient;
import com.assurcy2000.dto.SessionUser;
import com.assurcy2000.security.Permission;
import com.assurcy2000.security.Policy;
import com.assurcy2000.service.AssistantService;
import com.assurcy2000.service.exceptions.ForbiddenException;
import com.assurcy2000.service.exceptions.NotFoundException;
import com.assurcy2000.service.exceptions.ValidationException;
import com.assurcy2000.util.Views;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;

import java.io.IOException;
import java.util.Map;

/**
 * Assistant IA du client (remplace {@code AssistantServlet}).
 * <ul>
 *   <li>{@code GET  /client/assistant} : page de discussion, avec le résumé de la situation du client ;</li>
 *   <li>{@code POST /client/assistant/message} : appelé en {@code fetch} par {@code assistant.js}.
 *       Requête : {@code {"message": "..."}} ; réponse : {@code {"reply": "..."}} ou {@code {"error": "..."}}.</li>
 * </ul>
 * Le jeton CSRF est envoyé par {@code assistant.js} dans l'en-tête {@code X-CSRF-Token}
 * ({@code window.CSRF_TOKEN}, défini dans {@code assistant.jsp}) et vérifié par Spring Security.
 * <p>
 * Le JSON est lu et écrit comme dans la version JEE, avec un {@link ObjectMapper} : on garde ainsi
 * la limite de taille du message (lue avant de parser) et le même format de réponse pour {@code assistant.js}.
 */
@Controller
public class AssistantController {

    private static final Logger LOG = LoggerFactory.getLogger(AssistantController.class);

    /** Taille maximale du corps de la requête (le message lui-même est limité à 500 caractères par le service). */
    private static final int MAX_BODY_BYTES = 4096;
    /** Délai minimal entre deux messages d'un même client (protège le quota de l'API). */
    private static final long MIN_INTERVAL_MS = 2000;
    /** Attribut de session : heure du dernier message envoyé à l'IA. */
    private static final String LAST_CALL = "assistantLastCall";
    private static final ObjectMapper JSON = new ObjectMapper();

    private final AssistantService assistant;

    public AssistantController(AssistantService assistant) {
        this.assistant = assistant;
    }

    @GetMapping("/client/assistant")
    public String page(@AuthenticationPrincipal SessionUser me, Model model) {
        // Record lu tel quel par la JSP : ${overview.contractCount}…
        model.addAttribute("overview", assistant.overview(me));
        return Views.CLIENT_ASSISTANT;
    }

    /**
     * Pose la question à l'assistant et renvoie sa réponse en JSON.
     * Les erreurs prévues renvoient aussi du JSON ({@code {"error": "..."}}) que {@code assistant.js} affiche.
     */
    @PostMapping("/client/assistant/message")
    public void message(@AuthenticationPrincipal SessionUser me, HttpServletRequest request,
                        HttpServletResponse response) throws IOException {
        Policy.require(me, Permission.AI_ASSISTANT);
        String message = readMessage(request);
        if (message == null) {
            json(response, HttpServletResponse.SC_BAD_REQUEST, "error", "Message invalide.");
            return;
        }
        if (tooFast(request)) {
            json(response, 429, "error", "Merci de patienter quelques secondes entre deux messages.");
            return;
        }
        try {
            json(response, HttpServletResponse.SC_OK, "reply", assistant.ask(me, message));
        } catch (ValidationException e) {
            json(response, HttpServletResponse.SC_BAD_REQUEST, "error", e.firstMessage());
        } catch (AiClient.NotConfiguredException e) {
            LOG.warn("Assistant IA : {}", e.getMessage());
            json(response, HttpServletResponse.SC_SERVICE_UNAVAILABLE, "error",
                    "L'assistant n'est pas encore disponible.");
        } catch (ForbiddenException | NotFoundException e) {
            throw e; // traitées par GlobalExceptionHandler (403 / 404)
        } catch (IOException | RuntimeException e) {
            LOG.warn("Assistant IA : échec", e);
            json(response, HttpServletResponse.SC_BAD_GATEWAY, "error",
                    "L'assistant est indisponible pour le moment. Réessayez plus tard.");
        }
    }

    /**
     * Lit {@code {"message": "..."}} dans le corps de la requête.
     *
     * @return le message, ou {@code null} si le corps est vide, trop gros ou n'est pas le JSON attendu
     */
    private static String readMessage(HttpServletRequest request) throws IOException {
        byte[] body = request.getInputStream().readNBytes(MAX_BODY_BYTES + 1);
        if (body.length == 0 || body.length > MAX_BODY_BYTES) return null;
        try {
            JsonNode message = JSON.readTree(body).get("message");
            return message != null && message.isTextual() ? message.asText() : null;
        } catch (IOException e) {
            return null;
        }
    }

    /**
     * @return {@code true} si le client a envoyé un message il y a moins de {@link #MIN_INTERVAL_MS} ms
     */
    private static boolean tooFast(HttpServletRequest request) {
        HttpSession session = request.getSession();
        long now = System.currentTimeMillis();
        Long last = (Long) session.getAttribute(LAST_CALL);
        if (last != null && now - last < MIN_INTERVAL_MS) return true;
        session.setAttribute(LAST_CALL, now);
        return false;
    }

    private static void json(HttpServletResponse response, int status, String key, String value) throws IOException {
        response.setStatus(status);
        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");
        response.getWriter().write(JSON.writeValueAsString(Map.of(key, value)));
    }
}
