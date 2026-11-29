package com.assurcy2000.repository;

import com.assurcy2000.model.Contract;
import com.assurcy2000.model.enums.ContractStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

/**
 * Accès aux contrats ({@link Contract}). Remplacera {@code ContractDao}.
 * <p>
 * Pour l'instant, seulement ce dont les sinistres ont besoin ({@code findById} vient de
 * {@link JpaRepository}). À compléter avec les autres requêtes de {@code ContractDao} lors de la
 * migration des contrats.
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
}
