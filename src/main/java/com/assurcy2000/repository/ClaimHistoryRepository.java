package com.assurcy2000.repository;

import com.assurcy2000.model.ClaimHistory;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

/**
 * Accès à l'historique des statuts des sinistres ({@link ClaimHistory}). Remplace {@code ClaimHistoryDao}.
 */
public interface ClaimHistoryRepository extends JpaRepository<ClaimHistory, Long> {

    /**
     * @param claimId identifiant du sinistre
     * @return les changements de statut, avec leur auteur, du plus ancien au plus récent
     */
    @Query("select h from ClaimHistory h left join fetch h.changedBy where h.claim.id = :claimId order by h.changedAt, h.id")
    List<ClaimHistory> findByClaim(@Param("claimId") Long claimId);
}
