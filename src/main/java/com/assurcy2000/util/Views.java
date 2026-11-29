package com.assurcy2000.util;

/**
 * Noms des vues, renvoyés par les contrôleurs ({@code return Views.LOGIN;}).
 * <p>
 * Avec Spring MVC, on donne un nom logique : {@code spring.mvc.view.prefix} ({@code /WEB-INF/views/})
 * et {@code spring.mvc.view.suffix} ({@code .jsp}) sont ajoutés automatiquement.
 * Ex. {@code "auth/login"} → {@code /WEB-INF/views/auth/login.jsp}.
 */
public final class Views {

    public static final String LOGIN = "auth/login";
    public static final String REGISTER = "auth/register";

    public static final String PROFILE = "common/profile";

    public static final String CLIENT_CONTRACTS = "client/contracts";
    public static final String CLIENT_CONTRACT = "client/contract-detail";
    public static final String CLIENT_CLAIMS = "client/claims";
    public static final String CLIENT_CLAIM = "client/claim-detail";
    public static final String CLIENT_CLAIM_FORM = "client/claim-form";
    public static final String CLIENT_PAYMENTS = "client/payments";
    public static final String CLIENT_GUARANTEES = "client/guarantees";
    public static final String CLIENT_ASSISTANT = "client/assistant";
    public static final String CLIENT_HISTORY = "client/history";
    public static final String CLIENT_DASHBOARD = "client/dashboard";

    public static final String AGENT_CLIENTS = "agent/clients";
    public static final String AGENT_CONTRACTS = "agent/contracts";
    public static final String AGENT_CONTRACT = "agent/contract-form";
    public static final String AGENT_CONTRACT_DETAIL = "agent/contract-detail";
    public static final String AGENT_CONTRACT_TERMINATE = "agent/contract-terminate";
    public static final String AGENT_CLAIMS = "agent/claims";
    public static final String AGENT_PAYMENTS = "agent/payments";
    public static final String AGENT_GUARANTEES = "agent/guarantees";

    public static final String ADMIN_USERS = "admin/users";
    public static final String ADMIN_USER_EDIT = "admin/user-edit";
    public static final String ADMIN_TYPES = "admin/types";
    public static final String STATS = "admin/stats";

    /**
     * Chemin complet de la JSP, pour les rares cas où l'on fait un forward à la main
     * (hors contrôleur, ex. {@code LoginFailureHandler}).
     *
     * @param view nom logique (ex. {@link #LOGIN})
     * @return le chemin de la JSP (ex. {@code /WEB-INF/views/auth/login.jsp})
     */
    public static String jsp(String view) {
        return "/WEB-INF/views/" + view + ".jsp";
    }

    private Views() { }
}
