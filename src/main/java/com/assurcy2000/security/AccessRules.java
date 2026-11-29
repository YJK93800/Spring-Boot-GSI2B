package com.assurcy2000.security;

import com.assurcy2000.dto.SessionUser;
import com.assurcy2000.model.Role;

import java.util.Map;
import java.util.Set;

/**
 * Quel rôle a accès à quel espace, selon le préfixe de l'URL. Remplace {@code RoleFilter}.
 * <p>
 * {@link #RULES} reste la seule définition : {@link SecurityConfig} en fait les règles Spring Security,
 * et {@link LoginSuccessHandler} l'utilise (via {@link #isAllowed}) pour vérifier la page mémorisée
 * avant d'y rediriger après la connexion.
 */
public final class AccessRules {

    /** Préfixe d'URL → rôles autorisés. L'espace agent est aussi ouvert à l'administrateur. */
    public static final Map<String, Set<String>> RULES = Map.of(
            "/client/", Set.of(Role.CLIENT),
            "/agent/", Set.of(Role.AGENT, Role.ADMIN),
            "/admin/", Set.of(Role.ADMIN));

    private AccessRules() { }

    /**
     * La page est-elle accessible pour cet utilisateur ?
     * Les pages hors {@code /client/}, {@code /agent/} et {@code /admin/} ne dépendent pas du rôle.
     *
     * @param path chemin dans l'application, avec ou sans query string ({@code "/admin/users?id=3"})
     * @param user utilisateur connecté (peut être {@code null})
     * @return {@code true} si l'utilisateur peut ouvrir cette page
     */
    public static boolean isAllowed(String path, SessionUser user) {
        int query = path.indexOf('?');
        // "/" final : "/admin" doit être traité comme "/admin/"
        String normalized = (query >= 0 ? path.substring(0, query) : path) + "/";
        for (var rule : RULES.entrySet()) {
            if (normalized.startsWith(rule.getKey())) {
                return user != null && rule.getValue().contains(user.role());
            }
        }
        return true;
    }
}
