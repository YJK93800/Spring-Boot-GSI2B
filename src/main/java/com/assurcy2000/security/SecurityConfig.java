package com.assurcy2000.security;

import jakarta.servlet.DispatcherType;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.csrf.XorCsrfTokenRequestAttributeHandler;

/**
 * Configuration Spring Security. Remplace les trois filtres de la version JEE :
 * <ul>
 *   <li>{@code CsrfFilter} → {@code csrf(...)} : jeton vérifié sur chaque POST ;</li>
 *   <li>{@code AuthFilter} → {@code anyRequest().authenticated()} + {@code formLogin(...)} ;</li>
 *   <li>{@code RoleFilter} → une règle {@code hasAnyAuthority} par préfixe de {@link AccessRules#RULES}.</li>
 * </ul>
 * La vérification de l'email et du mot de passe est faite par {@link AppAuthenticationProvider}
 * (Spring le trouve tout seul, c'est un {@code @Component}).
 */
@Configuration
@EnableWebSecurity
public class SecurityConfig {

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http,
                                            LoginSuccessHandler loginSuccess,
                                            LoginFailureHandler loginFailure) throws Exception {
        // Jeton CSRF chargé à chaque requête : il est disponible dans toutes les JSP via ${_csrf.token}
        // (csrf.jspf), y compris dans les fragments inclus en bas de page comme la sidebar.
        XorCsrfTokenRequestAttributeHandler csrfHandler = new XorCsrfTokenRequestAttributeHandler();
        csrfHandler.setCsrfRequestAttributeName(null);

        http
            .csrf(csrf -> csrf.csrfTokenRequestHandler(csrfHandler))

            .authorizeHttpRequests(auth -> {
                // Les forwards vers les JSP, les includes et les pages d'erreur ne sont pas revérifiés :
                // la requête d'origine l'a déjà été.
                auth.dispatcherTypeMatchers(DispatcherType.FORWARD, DispatcherType.INCLUDE, DispatcherType.ERROR)
                        .permitAll();
                // Pages publiques (comme AuthFilter.isPublic)
                auth.requestMatchers("/login", "/register", "/css/**", "/js/**", "/error").permitAll();
                // Espaces par rôle (comme RoleFilter) : /client/** → CLIENT, /agent/** → AGENT ou ADMIN…
                AccessRules.RULES.forEach((prefix, roles) ->
                        auth.requestMatchers(prefix + "**").hasAnyAuthority(roles.toArray(String[]::new)));
                // Tout le reste (/, /profile…) : il suffit d'être connecté
                auth.anyRequest().authenticated();
            })

            .formLogin(form -> form
                    .loginPage("/login")              // GET  /login → LoginController (notre JSP)
                    .loginProcessingUrl("/login")     // POST /login → traité par Spring Security
                    .usernameParameter("email")
                    .passwordParameter("password")
                    .successHandler(loginSuccess)
                    .failureHandler(loginFailure)
                    .permitAll())

            .logout(logout -> logout
                    .logoutUrl("/logout")             // POST /logout (formulaire de la sidebar, avec jeton CSRF)
                    .logoutSuccessHandler((request, response, authentication) -> {
                        // la session a été invalidée : le message va dans une nouvelle session
                        UserSession.success(request, "Vous avez été déconnecté.");
                        response.sendRedirect(request.getContextPath() + "/login");
                    }));

        return http.build();
    }
}
