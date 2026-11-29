package com.assurcy2000.service;

import com.assurcy2000.dto.ClientDetail;
import com.assurcy2000.dto.ClientSummary;
import com.assurcy2000.dto.SessionUser;
import com.assurcy2000.model.User;
import com.assurcy2000.repository.ClaimRepository;
import com.assurcy2000.repository.ContractRepository;
import com.assurcy2000.repository.UserRepository;
import com.assurcy2000.security.Policy;
import com.assurcy2000.service.exceptions.NotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;

import static com.assurcy2000.security.Permission.*;

/**
 * Consultation des clients par l'agent : recherche et fiche (coordonnées, contrats, sinistres).
 * La correction du nom passe par {@link UserService#updateName}.
 */
@Service
public class ClientService {

    private final UserRepository users;
    private final ContractRepository contracts;
    private final ClaimRepository claims;

    /**
     * Spring appelle ce constructeur et lui passe les beans (injection par constructeur).
     */
    public ClientService(UserRepository users, ContractRepository contracts, ClaimRepository claims) {
        this.users = users;
        this.contracts = contracts;
        this.claims = claims;
    }

    /**
     * Clients correspondant au mot-clé (prénom, nom, email, téléphone), avec leur nombre de contrats.
     *
     * @param actor   agent ou administrateur connecté
     * @param keyword mot-clé ({@code null} ou vide : tous les clients)
     * @return les clients trouvés, triés par nom puis prénom
     */
    @Transactional(readOnly = true)
    public List<ClientSummary> search(SessionUser actor, String keyword) {
        Policy.require(actor, CLIENT_READ);
        Map<Long, Long> counts = contracts.countByClient();
        return users.searchClients(keyword).stream()
                .map(u -> new ClientSummary(u, counts.getOrDefault(u.getId(), 0L)))
                .toList();
    }

    /**
     * Fiche d'un client : coordonnées, contrats et sinistres.
     *
     * @param actor    agent connecté (doit pouvoir lire clients, contrats et sinistres)
     * @param clientId identifiant du client
     * @return la fiche du client
     * @throws com.assurcy2000.service.exceptions.ForbiddenException s'il manque un des droits de lecture
     * @throws NotFoundException si le compte n'existe pas ou n'est pas un client
     */
    @Transactional(readOnly = true)
    public ClientDetail getDetail(SessionUser actor, Long clientId) {
        Policy.require(actor, CLIENT_READ);
        Policy.require(actor, CONTRACT_READ_ALL);
        Policy.require(actor, CLAIM_READ_ALL);
        User client = users.findWithRoleById(clientId)
                .filter(User::isClient)
                .orElseThrow(() -> new NotFoundException("Client introuvable."));
        return new ClientDetail(client, contracts.findByClient(clientId), claims.findByClient(clientId));
    }
}
