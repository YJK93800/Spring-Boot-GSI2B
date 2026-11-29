package com.assurcy2000.service;

import com.assurcy2000.dto.SessionUser;
import com.assurcy2000.dto.StatsView;
import com.assurcy2000.model.Role;
import com.assurcy2000.repository.ClaimRepository;
import com.assurcy2000.repository.ContractRepository;
import com.assurcy2000.repository.StatsJdbcRepository;
import com.assurcy2000.repository.UserRepository;
import com.assurcy2000.security.Policy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.TreeSet;

import static com.assurcy2000.security.Permission.STATS_READ;

/**
 * Tableau de bord des statistiques (agent et administrateur) : clients, contrats, sinistres et finances.
 * Les comptages simples passent par les repositories JPA, les sommes et les séries par mois par
 * {@link StatsJdbcRepository} (SQL direct).
 */
@Service
public class StatsService {

    private final ContractRepository contracts;
    private final ClaimRepository claims;
    private final UserRepository users;
    private final StatsJdbcRepository jdbc; // SQL direct, sur la connexion de la transaction en cours

    /**
     * Spring appelle ce constructeur et lui passe les beans (injection par constructeur).
     */
    public StatsService(ContractRepository contracts, ClaimRepository claims, UserRepository users,
                        StatsJdbcRepository jdbc) {
        this.contracts = contracts;
        this.claims = claims;
        this.users = users;
        this.jdbc = jdbc;
    }

    /**
     * Toutes les statistiques affichées sur {@code /admin/stats} et {@code /agent/stats}, lues dans une
     * seule transaction (chiffres cohérents entre eux).
     *
     * @param actor agent ou administrateur connecté
     * @return les statistiques
     * @throws com.assurcy2000.service.exceptions.ForbiddenException sans le droit {@code STATS_READ}
     */
    @Transactional(readOnly = true)
    public StatsView dashboard(SessionUser actor) {
        Policy.require(actor, STATS_READ);
        var revenue = jdbc.revenueByMonth();
        var indemnities = jdbc.indemnitiesByMonth();
        var started = jdbc.contractsByMonth();
        return new StatsView(
                users.countByRoleName(Role.CLIENT),
                jdbc.newClients(),
                jdbc.clientsByType(),
                contracts.countByStatus(),
                claims.countByStatus(),
                jdbc.activePremiums(),
                jdbc.paymentsReceived(),
                jdbc.indemnitiesPaid(),
                jdbc.averageProcessingDays(),
                mergeMonths(revenue, indemnities, started),
                revenue, indemnities, started);
    }

    /**
     * Tous les mois présents dans au moins une série, dans l'ordre (axe commun des graphiques).
     *
     * @param series séries indexées par mois ({@code AAAA-MM})
     * @return les mois, triés
     */
    @SafeVarargs
    static List<String> mergeMonths(Map<String, ?>... series) {
        TreeSet<String> months = new TreeSet<>();
        for (Map<String, ?> s : series) months.addAll(s.keySet());
        return List.copyOf(months);
    }
}
