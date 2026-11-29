package com.assurcy2000.security;

import com.assurcy2000.dto.SessionUser;
import com.assurcy2000.service.AuthService;
import com.assurcy2000.service.exceptions.AuthException;
import org.springframework.security.authentication.AuthenticationProvider;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Branche notre {@link AuthService#login} dans Spring Security.
 * <p>
 * Quand le formulaire {@code POST /login} est envoyé, Spring Security lit {@code email} et
 * {@code password} puis appelle {@link #authenticate}. On garde ainsi nos règles (email en minuscules,
 * même temps de réponse si le compte n'existe pas, compte désactivé) et nos messages d'erreur.
 * <p>
 * L'utilisateur connecté ("principal") est un {@link SessionUser}. Dans un contrôleur :
 * {@code @AuthenticationPrincipal SessionUser me}. Son autorité est le nom de son rôle
 * ({@code CLIENT}, {@code AGENT} ou {@code ADMIN}), vérifiée par {@code hasAuthority(...)}.
 */
@Component
public class AppAuthenticationProvider implements AuthenticationProvider {

    private final AuthService authService;

    public AppAuthenticationProvider(AuthService authService) {
        this.authService = authService;
    }

    /**
     * @param authentication email et mot de passe saisis
     * @return l'utilisateur authentifié, avec son rôle comme autorité
     * @throws AuthenticationException si les identifiants sont refusés (message affiché sur la page de connexion)
     */
    @Override
    public Authentication authenticate(Authentication authentication) throws AuthenticationException {
        String email = authentication.getName();
        Object credentials = authentication.getCredentials();
        String password = credentials == null ? null : credentials.toString();
        try {
            SessionUser user = SessionUser.from(authService.login(email, password));
            return UsernamePasswordAuthenticationToken.authenticated(
                    user, null, List.of(new SimpleGrantedAuthority(user.role())));
        } catch (AuthException e) {
            throw new BadCredentialsException(e.getMessage());
        }
    }

    @Override
    public boolean supports(Class<?> authentication) {
        return UsernamePasswordAuthenticationToken.class.isAssignableFrom(authentication);
    }
}
