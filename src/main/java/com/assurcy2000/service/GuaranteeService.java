package com.assurcy2000.service;

import com.assurcy2000.dto.GuaranteeRow;
import com.assurcy2000.dto.SessionUser;
import com.assurcy2000.dto.request.GuaranteeRequest;
import com.assurcy2000.model.Guarantee;
import com.assurcy2000.repository.GuaranteeRepository;
import com.assurcy2000.security.Policy;
import com.assurcy2000.service.exceptions.NotFoundException;
import com.assurcy2000.service.exceptions.ValidationException;
import com.assurcy2000.util.Strings;
import com.assurcy2000.util.Validation;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static com.assurcy2000.security.Permission.*;

/**
 * Catalogue des garanties (responsabilité civile, vol, incendie…) géré par l'agent :
 * création, modification, suppression, avec plafond et franchise.
 */
@Service
public class GuaranteeService {

    private final GuaranteeRepository guarantees;

    /**
     * Spring appelle ce constructeur et lui passe le bean (injection par constructeur).
     */
    public GuaranteeService(GuaranteeRepository guarantees) {
        this.guarantees = guarantees;
    }

    /**
     * Garanties actives, par nom (proposées dans les formulaires).
     *
     * @param actor utilisateur connecté
     * @return les garanties actives
     */
    @Transactional(readOnly = true)
    public List<Guarantee> listActive(SessionUser actor) {
        Policy.requireLoggedIn(actor);
        return guarantees.findByActiveTrueOrderByNameAsc();
    }

    /**
     * Catalogue complet pour la page de l'agent, avec le nombre de contrats qui utilisent chaque garantie.
     *
     * @param actor agent connecté
     * @return toutes les garanties, par nom
     * @throws com.assurcy2000.service.exceptions.ForbiddenException sans le droit {@code GUARANTEE_MANAGE}
     */
    @Transactional(readOnly = true)
    public List<GuaranteeRow> listForAgent(SessionUser actor) {
        Policy.require(actor, GUARANTEE_MANAGE);
        Map<Long, Long> counts = guarantees.countContractsByGuarantee();
        return guarantees.findAllByOrderByNameAsc().stream()
                .map(g -> new GuaranteeRow(g, counts.getOrDefault(g.getId(), 0L)))
                .toList();
    }

    /**
     * @param actor agent connecté
     * @param id    identifiant de la garantie
     * @return la garantie
     * @throws NotFoundException si elle n'existe pas
     */
    @Transactional(readOnly = true)
    public Guarantee get(SessionUser actor, Long id) {
        Policy.require(actor, GUARANTEE_MANAGE);
        return find(id);
    }

    /**
     * Crée une garantie. Le format des champs a été vérifié par le contrôleur ; revérifié ici,
     * avec ce qui demande la base (nom unique).
     *
     * @param actor agent connecté
     * @param req   saisie du formulaire
     * @return la garantie créée
     * @throws ValidationException si un champ est invalide ou si le nom est déjà pris
     */
    @Transactional
    public Guarantee create(SessionUser actor, GuaranteeRequest req) {
        Policy.require(actor, GUARANTEE_MANAGE);
        String name = checkFields(req);
        checkNameFree(name, null);
        Guarantee g = new Guarantee(name, Strings.blankToNull(req.description()),
                req.coverageLimit(), req.deductible());
        return guarantees.save(g);
    }

    /**
     * Modifie une garantie (nom, description, plafond, franchise).
     *
     * @param actor agent connecté
     * @param id    identifiant de la garantie
     * @param req   saisie du formulaire
     * @return la garantie modifiée
     * @throws NotFoundException   si elle n'existe pas
     * @throws ValidationException si un champ est invalide ou si le nom est déjà pris par une autre garantie
     */
    @Transactional
    public Guarantee update(SessionUser actor, Long id, GuaranteeRequest req) {
        Policy.require(actor, GUARANTEE_MANAGE);
        String name = checkFields(req);
        Guarantee g = find(id);
        checkNameFree(name, id);
        g.setName(name);
        g.setDescription(Strings.blankToNull(req.description()));
        g.setCoverageLimit(req.coverageLimit());
        g.setDeductible(req.deductible());
        return guarantees.save(g);
    }

    /**
     * Supprime une garantie qu'aucun contrat n'utilise.
     *
     * @param actor agent connecté
     * @param id    identifiant de la garantie
     * @return le nom de la garantie supprimée (pour le message)
     * @throws ValidationException si des contrats l'utilisent
     * @throws NotFoundException   si elle n'existe pas
     */
    @Transactional
    public String delete(SessionUser actor, Long id) {
        Policy.require(actor, GUARANTEE_MANAGE);
        Guarantee g = find(id);
        if (guarantees.isUsedInContract(id)) {
            throw new ValidationException(Map.of("id",
                    "La garantie « " + g.getName() + " » est utilisée par des contrats : elle ne peut pas être supprimée."));
        }
        guarantees.delete(g);
        return g.getName();
    }

    private Guarantee find(Long id) {
        if (id == null) throw new NotFoundException("Garantie introuvable.");
        return guarantees.findById(id).orElseThrow(() -> new NotFoundException("Garantie introuvable."));
    }

    /** Filet de sécurité : mêmes règles que le contrôleur, plus franchise ≤ plafond. */
    private static String checkFields(GuaranteeRequest req) {
        Map<String, String> errors = new HashMap<>();
        String name = Validation.guaranteeName(req.name(), errors);
        Validation.description(req.description(), errors);
        if (req.coverageLimit() != null && req.coverageLimit().signum() < 0) {
            errors.put("coverageLimit", "Le plafond doit être positif.");
        }
        if (req.deductible() != null && req.deductible().signum() < 0) {
            errors.put("deductible", "La franchise doit être positive.");
        }
        if (req.coverageLimit() != null && req.deductible() != null
                && req.deductible().compareTo(req.coverageLimit()) > 0) {
            errors.put("deductible", "La franchise ne peut pas dépasser le plafond.");
        }
        if (!errors.isEmpty()) throw new ValidationException(errors);
        return name;
    }

    /** Le nom doit être unique (on ignore la garantie elle-même lors d'une modification). */
    private void checkNameFree(String name, Long selfId) {
        guarantees.findByName(name)
                .filter(other -> !other.getId().equals(selfId))
                .ifPresent(other -> {
                    throw new ValidationException(Map.of("name", "Une garantie porte déjà ce nom."));
                });
    }
}
