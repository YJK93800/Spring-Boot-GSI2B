package com.assurcy2000.security;

import com.assurcy2000.dto.SessionUser;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;

/**
 * Ce qui reste à gérer nous-mêmes dans la session HTTP.
 * <p>
 * Spring Security s'occupe maintenant de la connexion, de la déconnexion, du jeton CSRF et de la page
 * mémorisée avant la connexion. On garde ici :
 * <ul>
 *   <li>l'utilisateur en session sous {@code "currentUser"}, lu par les JSP ({@code sessionScope.currentUser}) ;</li>
 *   <li>les messages « flash » affichés une fois sur la page suivante ({@code flash.jspf}).</li>
 * </ul>
 * Dans un contrôleur, ajouter un paramètre {@code HttpServletRequest request} pour appeler ces méthodes.
 */
public final class UserSession {

    /** Attribut de session : l'utilisateur connecté ({@link SessionUser}). */
    public static final String USER = "currentUser";
    /** Attribut de session : le message à afficher sur la page suivante. */
    public static final String FLASH = "flash";
    /** Attribut de session : le type du message ({@code "success"}, {@code "error"}…). */
    public static final String FLASH_TYPE = "flashType";

    /** Durée d'inactivité avant déconnexion : 30 minutes. */
    private static final int TIMEOUT_SECONDS = 30 * 60;

    private UserSession() { }

    /**
     * Utilisateur gardé en session, ou {@code null}. Dans un contrôleur, préférer
     * {@code @AuthenticationPrincipal SessionUser me}.
     *
     * @param req requête HTTP
     * @return l'utilisateur connecté, ou {@code null}
     */
    public static SessionUser currentUser(HttpServletRequest req) {
        HttpSession session = req.getSession(false);
        if (session == null) return null;
        return session.getAttribute(USER) instanceof SessionUser user ? user : null;
    }

    /**
     * Appelé par {@link LoginSuccessHandler} : met l'utilisateur en session pour les JSP.
     *
     * @param req  requête HTTP
     * @param user utilisateur qui vient de se connecter
     */
    static void login(HttpServletRequest req, SessionUser user) {
        HttpSession session = req.getSession();
        session.setAttribute(USER, user);
        session.setMaxInactiveInterval(TIMEOUT_SECONDS);
    }

    /**
     * Remplace l'utilisateur gardé en session après une modification de son compte (ex. nouveau nom).
     *
     * @param req  requête HTTP
     * @param user utilisateur mis à jour
     */
    public static void refresh(HttpServletRequest req, SessionUser user) {
        HttpSession session = req.getSession(false);
        if (session != null) {
            session.setAttribute(USER, user);
        }
    }

    /**
     * Message affiché une seule fois sur la page suivante (par flash.jspf).
     *
     * @param req     requête HTTP
     * @param message message à afficher
     * @param type    type du message ({@code "success"}, {@code "error"}…), utilisé comme classe CSS
     */
    public static void flash(HttpServletRequest req, String message, String type) {
        HttpSession session = req.getSession(); // crée une session si besoin (ex. juste après logout)
        session.setAttribute(FLASH, message);
        session.setAttribute(FLASH_TYPE, type);
    }

    /**
     * @param req     requête HTTP
     * @param message message de réussite affiché sur la page suivante
     */
    public static void success(HttpServletRequest req, String message) {
        flash(req, message, "success");
    }

    /**
     * @param req     requête HTTP
     * @param message message d'erreur affiché sur la page suivante
     */
    public static void error(HttpServletRequest req, String message) {
        flash(req, message, "error");
    }
}
