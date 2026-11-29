package com.assurcy2000.service;

import com.assurcy2000.dto.ChatLine;
import com.assurcy2000.dto.HistoryEntry;
import com.assurcy2000.dto.SessionUser;
import com.assurcy2000.model.Claim;
import com.assurcy2000.model.Contract;
import com.assurcy2000.model.enums.MessageRole;
import com.assurcy2000.repository.AiMessageRepository;
import com.assurcy2000.repository.ClaimRepository;
import com.assurcy2000.repository.ContractRepository;
import com.assurcy2000.security.Policy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import static com.assurcy2000.security.Permission.*;

/**
 * Historique des demandes du client ({@code /client/history}) : ses contrats et ses sinistres
 * dans l'ordre chronologique, et sa conversation avec l'assistant IA.
 */
@Service
public class HistoryService {

    /** Nombre maximal de messages de la conversation affichés. */
    public static final int CHAT_LIMIT = 100;

    private final ContractRepository contracts;
    private final ClaimRepository claims;
    private final AiMessageRepository messages;

    /**
     * Spring appelle ce constructeur et lui passe les beans (injection par constructeur).
     */
    public HistoryService(ContractRepository contracts, ClaimRepository claims, AiMessageRepository messages) {
        this.contracts = contracts;
        this.claims = claims;
        this.messages = messages;
    }

    /**
     * Les derniers messages échangés avec l'assistant, du plus ancien au plus récent.
     *
     * @param actor client connecté
     * @return les lignes de la conversation
     * @throws com.assurcy2000.service.exceptions.ForbiddenException si l'utilisateur n'a pas le droit {@code AI_ASSISTANT}
     */
    @Transactional(readOnly = true)
    public List<ChatLine> conversation(SessionUser actor) {
        Policy.require(actor, AI_ASSISTANT);
        return messages.findRecentByClient(actor.id(), CHAT_LIMIT).stream()
                .map(m -> new ChatLine(m.getRole() == MessageRole.USER, m.getContent(), m.getSentAt()))
                .toList();
    }

    /**
     * Demandes du client (déclarations de sinistre, souscriptions et renouvellements de contrat),
     * de la plus récente à la plus ancienne.
     *
     * @param actor client connecté
     * @return les demandes, avec un lien vers leur détail
     * @throws com.assurcy2000.service.exceptions.ForbiddenException s'il manque un des droits de lecture
     */
    @Transactional(readOnly = true)
    public List<HistoryEntry> requests(SessionUser actor) {
        Policy.require(actor, CLAIM_READ_OWN);
        Policy.require(actor, CONTRACT_READ_OWN);
        List<HistoryEntry> entries = new ArrayList<>();
        for (Claim c : claims.findByClient(actor.id())) {
            entries.add(new HistoryEntry(day(c.getDeclaredAt(), c.getClaimDate()), "Déclaration de sinistre",
                    c.getNumber(), "/client/claims?id=" + c.getId(), c.getStatus().name(), c.getStatus().getLabel()));
        }
        for (Contract c : contracts.findByClient(actor.id())) {
            String type = c.getPreviousContract() != null ? "Renouvellement de contrat" : "Souscription de contrat";
            entries.add(new HistoryEntry(day(c.getCreatedAt(), c.getStartDate()), type,
                    c.getNumber(), "/client/contracts?id=" + c.getId(), c.getStatus().name(), c.getStatus().getLabel()));
        }
        entries.sort(Comparator.comparing(HistoryEntry::date, Comparator.reverseOrder())
                .thenComparing(HistoryEntry::reference, Comparator.reverseOrder()));
        return entries;
    }

    /** Jour de la demande : date d'enregistrement si elle est connue, sinon la date métier. */
    private static LocalDate day(LocalDateTime recordedAt, LocalDate fallback) {
        return recordedAt != null ? recordedAt.toLocalDate() : fallback;
    }
}
