package com.assurcy2000.security;

import com.assurcy2000.util.FormView;
import com.assurcy2000.util.Views;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.authentication.AuthenticationFailureHandler;
import org.springframework.stereotype.Component;

import java.io.IOException;

/**
 * Après un échec de connexion : réaffiche le formulaire en 401 avec le message d'erreur,
 * comme l'ancien {@code LoginServlet}.
 * <p>
 * On fait un forward (et pas une redirection) : l'email saisi reste dans les paramètres de la requête,
 * et {@code <ui:field name="email">} le réaffiche ({@code param.email}).
 */
@Component
public class LoginFailureHandler implements AuthenticationFailureHandler {

    @Override
    public void onAuthenticationFailure(HttpServletRequest request, HttpServletResponse response,
                                        AuthenticationException exception) throws IOException, ServletException {
        // Nos messages viennent de AuthService (BadCredentialsException) ; tout autre échec
        // (base inaccessible…) reçoit un message générique, sans détail technique.
        String message = exception instanceof BadCredentialsException
                ? exception.getMessage()
                : "Connexion impossible pour le moment. Réessayez dans quelques instants.";
        request.setAttribute(FormView.GLOBAL_ERROR, message);
        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        request.getRequestDispatcher(Views.jsp(Views.LOGIN)).forward(request, response);
    }
}
