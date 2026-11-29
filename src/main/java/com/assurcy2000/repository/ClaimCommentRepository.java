package com.assurcy2000.repository;

import com.assurcy2000.model.ClaimComment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

/**
 * Accès aux commentaires internes des sinistres ({@link ClaimComment}). Remplace {@code ClaimCommentDao}.
 */
public interface ClaimCommentRepository extends JpaRepository<ClaimComment, Long> {

    /**
     * @param claimId identifiant du sinistre
     * @return les commentaires du sinistre avec leur auteur, du plus ancien au plus récent
     */
    @Query("select m from ClaimComment m join fetch m.author where m.claim.id = :claimId order by m.createdAt, m.id")
    List<ClaimComment> findByClaim(@Param("claimId") Long claimId);
}
