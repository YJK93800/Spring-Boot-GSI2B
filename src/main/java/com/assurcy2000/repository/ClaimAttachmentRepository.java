package com.assurcy2000.repository;

import com.assurcy2000.model.ClaimAttachment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

/**
 * Accès aux pièces justificatives des sinistres ({@link ClaimAttachment}). Remplace {@code ClaimAttachmentDao}.
 */
public interface ClaimAttachmentRepository extends JpaRepository<ClaimAttachment, Long> {

    /**
     * @param claimId identifiant du sinistre
     * @return les pièces du sinistre, dans l'ordre d'ajout
     */
    @Query("select a from ClaimAttachment a where a.claim.id = :claimId order by a.addedAt, a.id")
    List<ClaimAttachment> findByClaim(@Param("claimId") Long claimId);

    /**
     * Requête générée d'après le nom ({@code claim.id}).
     *
     * @param claimId identifiant du sinistre
     * @return le nombre de pièces déjà jointes au sinistre
     */
    long countByClaimId(Long claimId);
}
