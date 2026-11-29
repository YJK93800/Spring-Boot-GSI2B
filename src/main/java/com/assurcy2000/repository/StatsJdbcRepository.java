package com.assurcy2000.repository;

import com.assurcy2000.model.Role;
import com.assurcy2000.model.enums.ClaimStatus;
import com.assurcy2000.model.enums.ContractStatus;
import com.assurcy2000.model.enums.PaymentStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Statistiques calculées en SQL direct (JDBC), sans passer par Hibernate. Remplace {@code StatsJdbcDao}.
 * <p>
 * C'est la partie « JDBC » de la couche de persistance demandée par le sujet : sommes, moyennes et
 * regroupements par mois sont plus simples à écrire en SQL qu'en JPQL.
 * <p>
 * {@link JdbcTemplate} remplace le code JDBC écrit à la main ({@code session.doReturningWork},
 * {@code PreparedStatement}, {@code ResultSet}, fermeture des ressources) : on lui donne la requête
 * et ses paramètres, il s'occupe du reste. Dans un service {@code @Transactional}, il utilise la même
 * connexion que Hibernate.
 */
@Repository
public class StatsJdbcRepository {

    private final JdbcTemplate jdbc;

    public StatsJdbcRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** @return somme des primes des contrats actifs */
    public BigDecimal activePremiums() {
        return scalar("SELECT COALESCE(SUM(prime), 0) FROM contrat WHERE statut = ?", ContractStatus.ACTIF);
    }

    /** @return somme des paiements effectués (chiffre d'affaires encaissé) */
    public BigDecimal paymentsReceived() {
        return scalar("SELECT COALESCE(SUM(montant), 0) FROM paiement WHERE statut = ?", PaymentStatus.EFFECTUE);
    }

    /** @return somme des indemnisations versées */
    public BigDecimal indemnitiesPaid() {
        return scalar("SELECT COALESCE(SUM(montant_indemnise), 0) FROM sinistre WHERE statut = ?", ClaimStatus.INDEMNISE);
    }

    /** @return nombre de clients inscrits ces 30 derniers jours */
    public long newClients() {
        return scalar("SELECT COUNT(*) FROM utilisateur u JOIN role r ON r.id = u.role_id "
                + "WHERE r.nom = ? AND u.date_creation >= DATE_SUB(NOW(), INTERVAL 30 DAY)", Role.CLIENT).longValue();
    }

    /** @return délai moyen déclaration → indemnisation, en jours ; {@code null} si aucun sinistre indemnisé */
    public BigDecimal averageProcessingDays() {
        return scalar("SELECT AVG(GREATEST(0, DATEDIFF(date_indemnisation, DATE(date_declaration)))) "
                + "FROM sinistre WHERE statut = ? AND date_indemnisation IS NOT NULL", ClaimStatus.INDEMNISE);
    }

    /** @return nom du type → nombre de clients ayant un contrat en cours de ce type (tous les types, même à 0) */
    public Map<String, Long> clientsByType() {
        Object[] inForce = ContractStatus.IN_FORCE.toArray();
        return map("SELECT t.nom, COUNT(DISTINCT c.client_id) FROM type_assurance t "
                + "LEFT JOIN contrat c ON c.type_assurance_id = t.id AND c.statut IN (" + placeholders(inForce.length) + ") "
                + "GROUP BY t.id, t.nom ORDER BY t.nom", rs -> rs.getLong(2), inForce);
    }

    /** @return mois ({@code AAAA-MM}) → paiements encaissés ce mois-là */
    public Map<String, BigDecimal> revenueByMonth() {
        return map("SELECT DATE_FORMAT(date_paiement, '%Y-%m') AS mois, SUM(montant) "
                + "FROM paiement WHERE statut = ? AND date_paiement IS NOT NULL "
                + "GROUP BY mois ORDER BY mois", rs -> rs.getBigDecimal(2), PaymentStatus.EFFECTUE);
    }

    /** @return mois ({@code AAAA-MM}) → indemnisations versées ce mois-là */
    public Map<String, BigDecimal> indemnitiesByMonth() {
        return map("SELECT DATE_FORMAT(date_indemnisation, '%Y-%m') AS mois, SUM(montant_indemnise) "
                + "FROM sinistre WHERE statut = ? AND date_indemnisation IS NOT NULL "
                + "GROUP BY mois ORDER BY mois", rs -> rs.getBigDecimal(2), ClaimStatus.INDEMNISE);
    }

    /** @return mois ({@code AAAA-MM}) → nombre de contrats commencés ce mois-là (hors contrats en attente) */
    public Map<String, Long> contractsByMonth() {
        return map("SELECT DATE_FORMAT(date_debut, '%Y-%m') AS mois, COUNT(*) "
                + "FROM contrat WHERE statut <> ? GROUP BY mois ORDER BY mois", rs -> rs.getLong(2), ContractStatus.EN_ATTENTE);
    }

    // ---------------------------------------------------------------- aides

    /** Lit la valeur de la 2e colonne d'une ligne. */
    @FunctionalInterface
    private interface ValueReader<V> {
        V read(ResultSet rs) throws SQLException;
    }

    /**
     * Requête à deux colonnes (clé, valeur) → map, dans l'ordre des lignes.
     */
    private <V> Map<String, V> map(String sql, ValueReader<V> value, Object... params) {
        return jdbc.query(sql, rs -> {
            Map<String, V> result = new LinkedHashMap<>();
            while (rs.next()) result.put(rs.getString(1), value.read(rs));
            return result;
        }, args(params));
    }

    /**
     * Requête qui renvoie une seule valeur ; {@code 0} s'il n'y a pas de ligne, {@code null} si la valeur
     * est NULL (ex. moyenne sans aucune ligne).
     */
    private BigDecimal scalar(String sql, Object... params) {
        return jdbc.query(sql, rs -> rs.next() ? rs.getBigDecimal(1) : BigDecimal.ZERO, args(params));
    }

    /** Les enums sont enregistrés par leur nom (colonnes VARCHAR) : on passe {@code name()} à la requête. */
    private static Object[] args(Object... params) {
        Object[] result = new Object[params.length];
        for (int i = 0; i < params.length; i++) {
            Object p = params[i];
            result[i] = p instanceof Enum<?> e ? e.name() : p;
        }
        return result;
    }

    private static String placeholders(int n) {
        return String.join(", ", Collections.nCopies(n, "?"));
    }
}
