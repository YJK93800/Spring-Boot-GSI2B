package com.assurcy2000.repository;

import com.assurcy2000.model.AiMessage;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Accès aux messages échangés avec l'assistant IA ({@link AiMessage}). Remplace {@code AiMessageDao}.
 */
public interface AiMessageRepository extends JpaRepository<AiMessage, Long> {

    /**
     * Messages d'un client, du plus récent au plus ancien ; utiliser plutôt {@link #findRecentByClient}.
     *
     * @param clientId identifiant du client
     * @param page     nombre de messages à lire ({@code PageRequest.of(0, limite)}, remplace {@code setMaxResults})
     * @return les messages, du plus récent au plus ancien
     */
    @Query("select m from AiMessage m where m.client.id = :clientId order by m.sentAt desc, m.id desc")
    List<AiMessage> findLatestByClient(@Param("clientId") Long clientId, Pageable page);

    /**
     * Les {@code limit} derniers messages d'un client, remis dans l'ordre de la conversation
     * (du plus ancien au plus récent).
     *
     * @param clientId identifiant du client
     * @param limit    nombre maximal de messages
     * @return les messages, du plus ancien au plus récent
     */
    default List<AiMessage> findRecentByClient(Long clientId, int limit) {
        List<AiMessage> ordered = new ArrayList<>(findLatestByClient(clientId, PageRequest.of(0, limit)));
        Collections.reverse(ordered);
        return ordered;
    }
}
