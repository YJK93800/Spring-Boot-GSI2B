package com.assurcy2000.repository;

import com.assurcy2000.model.Claim;
import com.assurcy2000.model.enums.ClaimStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Accès aux sinistres ({@link Claim}). Remplace {@code ClaimDao}.
 * <p>
 * Les requêtes de lecture chargent aussi le contrat, son client et l'agent du sinistre
 * ({@code join fetch}) : les pages les affichent après la fin de la transaction.
 */
public interface ClaimRepository extends JpaRepository<Claim, Long> {

    /** Début des requêtes de lecture : sinistre + contrat + client + agent (facultatif). */
    String SELECT = "select s from Claim s join fetch s.contract c join fetch c.client cl left join fetch s.agent a";

    /**
     * Sinistre avec son contrat, son client et son agent (remplace {@code ClaimDao.findById}).
     *
     * @param id identifiant du sinistre
     * @return le sinistre, ou vide s'il n'existe pas
     */
    @Query(SELECT + " where s.id = :id")
    Optional<Claim> findWithDetailsById(@Param("id") Long id);

    /**
     * Tous les sinistres, du plus récemment déclaré au plus ancien (remplace {@code ClaimDao.findAll}).
     *
     * @return tous les sinistres
     */
    @Query(SELECT + " order by s.declaredAt desc")
    List<Claim> findAllWithDetails();

    /**
     * Sinistres d'un client, du plus récemment déclaré au plus ancien.
     *
     * @param clientId identifiant du client
     * @return les sinistres du client
     */
    @Query(SELECT + " where cl.id = :clientId order by s.declaredAt desc")
    List<Claim> findByClient(@Param("clientId") Long clientId);

    /**
     * Plus grand numéro de sinistre commençant par le préfixe, pour calculer le suivant.
     *
     * @param prefix début du numéro (ex. {@code "SIN-2026-"})
     * @return le plus grand numéro, ou vide s'il n'y en a pas encore
     */
    // Tri sur la valeur numérique du compteur, pas sur le texte : avec des largeurs différentes
    // (ex. "SIN-2026-0002" des données de démo et "SIN-2026-000003"), max() sur le texte se trompe
    // et renverrait toujours le même numéro suivant (doublon sur la colonne UNIQUE).
    @Query("select s.number from Claim s where s.number like concat(:prefix, '%')"
            + " order by cast(substring(s.number, length(:prefix) + 1) as Integer) desc limit 1")
    Optional<String> findMaxNumberWithPrefix(@Param("prefix") String prefix);

    /**
     * Nombre de sinistres d'un client, sans les charger. Requête générée d'après le nom
     * ({@code contract.client.id}).
     *
     * @param clientId identifiant du client
     * @return le nombre de sinistres
     */
    long countByContractClientId(Long clientId);

    /**
     * Lignes (statut, nombre) ; utiliser plutôt {@link #countByStatus}.
     *
     * @return une ligne par statut présent en base
     */
    @Query("select s.status, count(s) from Claim s group by s.status")
    List<Object[]> countGroupedByStatus();

    /**
     * Nombre de sinistres par statut ; chaque statut est présent, à 0 au besoin.
     *
     * @return nombre de sinistres pour chaque statut
     */
    default Map<ClaimStatus, Long> countByStatus() {
        Map<ClaimStatus, Long> result = new EnumMap<>(ClaimStatus.class);
        for (ClaimStatus status : ClaimStatus.values()) result.put(status, 0L);
        for (Object[] row : countGroupedByStatus()) result.put((ClaimStatus) row[0], (Long) row[1]);
        return result;
    }
}
