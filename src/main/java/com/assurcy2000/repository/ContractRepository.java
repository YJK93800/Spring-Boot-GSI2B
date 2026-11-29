package com.assurcy2000.repository;

import com.assurcy2000.model.Contract;
import com.assurcy2000.model.enums.ContractStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Accès aux contrats ({@link Contract}). Remplacera {@code ContractDao}.
 * <p>
 * Pour l'instant, seulement ce dont les sinistres, la fiche client et le tableau de bord ont besoin ({@code findById}
 * vient de {@link JpaRepository}). À compléter avec les autres requêtes de {@code ContractDao} lors
 * de la migration des contrats.
 */
public interface ContractRepository extends JpaRepository<Contract, Long> {

    /** Début des requêtes de lecture : contrat + client + type d'assurance + agent (facultatif). */
    String SELECT = "select c from Contract c join fetch c.client cl join fetch c.insuranceType t left join fetch c.agent a";

    /**
     * Contrats d'un client ayant un statut donné, du plus récent (date de début) au plus ancien.
     *
     * @param clientId identifiant du client
     * @param status   statut recherché (ex. {@link ContractStatus#ACTIF})
     * @return les contrats, avec leur client, leur type d'assurance et leur agent
     */
    @Query(SELECT + " where cl.id = :clientId and c.status = :status order by c.startDate desc")
    List<Contract> findByClientAndStatus(@Param("clientId") Long clientId, @Param("status") ContractStatus status);

    /**
     * Tous les contrats d'un client, du plus récent (date de début) au plus ancien.
     *
     * @param clientId identifiant du client
     * @return les contrats, avec leur client, leur type d'assurance et leur agent
     */
    @Query(SELECT + " where cl.id = :clientId order by c.startDate desc")
    List<Contract> findByClient(@Param("clientId") Long clientId);

    /**
     * Contrats d'un client avec leurs garanties (une seule requête), du plus récent au plus ancien.
     *
     * @param clientId identifiant du client
     * @param statuses statuts retenus
     * @return les contrats, avec leur client, leur type d'assurance, leur agent et leurs garanties
     */
    @Query(SELECT + " left join fetch c.guarantees"
            + " where cl.id = :clientId and c.status in (:statuses) order by c.startDate desc")
    List<Contract> findByClientWithGuarantees(@Param("clientId") Long clientId,
                                              @Param("statuses") Collection<ContractStatus> statuses);

    /**
     * Lignes (id du client, nombre de contrats) ; utiliser plutôt {@link #countByClient}.
     *
     * @return une ligne par client qui a au moins un contrat
     */
    @Query("select c.client.id, count(c) from Contract c group by c.client.id")
    List<Object[]> countGroupedByClient();

    /**
     * Nombre de contrats de chaque client, en une seule requête (liste des clients de l'agent).
     *
     * @return id du client → nombre de contrats (les clients sans contrat sont absents)
     */
    default Map<Long, Long> countByClient() {
        return countGroupedByClient().stream()
                .collect(Collectors.toMap(row -> (Long) row[0], row -> (Long) row[1]));
    }
}
