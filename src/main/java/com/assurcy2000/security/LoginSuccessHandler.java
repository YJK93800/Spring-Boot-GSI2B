package com.assurcy2000.security;

import com.assurcy2000.dto.SessionUser;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;
import org.springframework.security.web.savedrequest.DefaultSavedRequest;
import org.springframework.security.web.savedrequest.HttpSessionRequestCache;
import org.springframework.security.web.savedrequest.RequestCache;
import org.springframework.security.web.savedrequest.SavedRequest;
import org.springframework.stereotype.Component;

import java.io.IOException;

/**
 * Après une connexion réussie (reprend la fin de l'ancien {@code LoginServlet.doPost}).
 * <ol>
 *   <li>met l'utilisateur en session sous {@code "currentUser"}, comme avant : les JSP
 *       ({@code sessionScope.currentUser}) n'ont pas à changer ;</li>
 *   <li>redirige vers la page demandée avant la connexion (mémorisée par Spring Security)
 *       si le rôle y a accès, sinon vers l'accueil du rôle.</li>
 * </ol>
 * Spring Security a déjà changé l'identifiant de session et le jeton CSRF (protection contre la
 * fixation de session), comme le faisait {@code UserSession.login}.
 */
@Component
public class LoginSuccessHandler implements AuthenticationSuccessHandler {

    private final RequestCache requestCache = new HttpSessionRequestCache();

    @Override
    public void onAuthenticationSuccess(HttpServletRequest request, HttpServletResponse response,
                                        Authentication authentication) throws IOException {
        SessionUser user = (SessionUser) authentication.getPrincipal();
        UserSession.login(request, user);

        String target = user.homePath();
        SavedRequest saved = requestCache.getRequest(request, response);
        if (saved instanceof DefaultSavedRequest s) {
            String path = s.getServletPath() + (s.getPathInfo() == null ? "" : s.getPathInfo())
                    + (s.getQueryString() == null ? "" : "?" + s.getQueryString());
            if (isAppPage(path) && AccessRules.isAllowed(path, user)) {
                target = path;
            }
        }
        requestCache.removeRequest(request, response);
        response.sendRedirect(request.getContextPath() + target);
    }

    /**
     * Écarte les requêtes automatiques du navigateur (ex. {@code /.well-known/...}) et les pages d'erreur,
     * qui peuvent être mémorisées à la place de la vraie page.
     */
    private static boolean isAppPage(String path) {
        return path.startsWith("/") && !path.startsWith("/.") && !path.startsWith("/error");
    }
}
