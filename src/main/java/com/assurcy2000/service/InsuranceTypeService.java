package com.assurcy2000.service;

import com.assurcy2000.dto.InsuranceTypeRow;
import com.assurcy2000.dto.SessionUser;
import com.assurcy2000.dto.request.InsuranceTypeRequest;
import com.assurcy2000.model.Guarantee;
import com.assurcy2000.model.InsuranceType;
import com.assurcy2000.repository.GuaranteeRepository;
import com.assurcy2000.repository.InsuranceTypeRepository;
import com.assurcy2000.security.Policy;
import com.assurcy2000.service.exceptions.NotFoundException;
import com.assurcy2000.service.exceptions.ValidationException;
import com.assurcy2000.util.Strings;
import com.assurcy2000.util.Validation;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static com.assurcy2000.security.Permission.*;

/**
 * Types d'assurance (automobile, habitation, santé…) gérés par l'administrateur : nom, description,
 * prix de base et garanties proposées. Un type désactivé n'est plus proposé pour un nouveau contrat ;
 * un type utilisé par des contrats ne peut pas être supprimé.
 * <p>
 * Ajouter un type se fait depuis l'interface, sans toucher au code (exigence 2.3 du sujet).
 */
@Service
public class InsuranceTypeService {

    private final InsuranceTypeRepository insuranceTypes;
    private final GuaranteeRepository guarantees;

    /**
     * Spring appelle ce constructeur et lui passe les beans (injection par constructeur).
     */
    public InsuranceTypeService(InsuranceTypeRepository insuranceTypes, GuaranteeRepository guarantees) {
        this.insuranceTypes = insuranceTypes;
        this.guarantees = guarantees;
    }

    /**
     * @param actor utilisateur connecté
     * @return les types actifs, avec leurs garanties, par nom
     */
    @Transactional(readOnly = true)
    public List<InsuranceType> listActive(SessionUser actor) {
        Policy.requireLoggedIn(actor);
        return insuranceTypes.findAllActiveWithGuarantees();
    }

    /**
     * @param actor utilisateur connecté
     * @return tous les types, avec leurs garanties, par nom
     */
    @Transactional(readOnly = true)
    public List<InsuranceType> listAll(SessionUser actor) {
        Policy.requireLoggedIn(actor);
        return insuranceTypes.findAllWithGuarantees();
    }

    /**
     * Page de l'administrateur : tous les types, avec le nombre de contrats de chacun.
     *
     * @param actor administrateur connecté
     * @return les lignes du tableau
     * @throws com.assurcy2000.service.exceptions.ForbiddenException sans le droit {@code INSURANCE_TYPE_MANAGE}
     */
    @Transactional(readOnly = true)
    public List<InsuranceTypeRow> listForAdmin(SessionUser actor) {
        Policy.require(actor, INSURANCE_TYPE_MANAGE);
        Map<Long, Long> counts = insuranceTypes.countContractsByType();
        return insuranceTypes.findAllWithGuarantees().stream()
                .map(t -> new InsuranceTypeRow(t, counts.getOrDefault(t.getId(), 0L)))
                .toList();
    }

    /**
     * Garanties proposées dans le formulaire (toutes, par nom).
     *
     * @param actor administrateur connecté
     * @return toutes les garanties
     */
    @Transactional(readOnly = true)
    public List<Guarantee> guaranteeChoices(SessionUser actor) {
        Policy.require(actor, INSURANCE_TYPE_MANAGE);
        return guarantees.findAllByOrderByNameAsc();
    }

    /**
     * @param actor administrateur connecté
     * @param id    identifiant du type
     * @return le type, avec ses garanties
     * @throws NotFoundException s'il n'existe pas
     */
    @Transactional(readOnly = true)
    public InsuranceType get(SessionUser actor, Long id) {
        Policy.require(actor, INSURANCE_TYPE_MANAGE);
        return find(id);
    }

    /**
     * Crée un type d'assurance (actif).
     *
     * @param actor administrateur connecté
     * @param req   saisie du formulaire, déjà vérifiée par le contrôleur
     * @return le type créé
     * @throws ValidationException si un champ est invalide, si le nom est pris ou si une garantie n'existe plus
     */
    @Transactional
    public InsuranceType create(SessionUser actor, InsuranceTypeRequest req) {
        Policy.require(actor, INSURANCE_TYPE_MANAGE);
        String name = checkFields(req);
        checkNameFree(name, null);
        InsuranceType t = new InsuranceType(name, Strings.blankToNull(req.description()), req.basePrice());
        t.getGuarantees().addAll(findGuarantees(req.guaranteeIds()));
        return insuranceTypes.save(t);
    }

    /**
     * Modifie un type d'assurance (nom, description, prix de base, garanties proposées).
     *
     * @param actor administrateur connecté
     * @param id    identifiant du type
     * @param req   saisie du formulaire, déjà vérifiée par le contrôleur
     * @return le type modifié
     * @throws NotFoundException   s'il n'existe pas
     * @throws ValidationException si un champ est invalide, si le nom est pris ou si une garantie n'existe plus
     */
    @Transactional
    public InsuranceType update(SessionUser actor, Long id, InsuranceTypeRequest req) {
        Policy.require(actor, INSURANCE_TYPE_MANAGE);
        String name = checkFields(req);
        InsuranceType t = find(id);
        checkNameFree(name, id);
        Set<Guarantee> chosen = findGuarantees(req.guaranteeIds());
        t.setName(name);
        t.setDescription(Strings.blankToNull(req.description()));
        t.setBasePrice(req.basePrice());
        // modifier la collection chargée (pas la remplacer) : Hibernate ne réécrit que les lignes changées
        t.getGuarantees().retainAll(chosen);
        t.getGuarantees().addAll(chosen);
        return insuranceTypes.save(t);
    }

    /**
     * Active ou désactive un type (un type désactivé n'est plus proposé pour un nouveau contrat).
     *
     * @param actor  administrateur connecté
     * @param id     identifiant du type
     * @param active {@code true} pour l'activer
     * @return le type modifié
     */
    @Transactional
    public InsuranceType setActive(SessionUser actor, Long id, boolean active) {
        Policy.require(actor, INSURANCE_TYPE_MANAGE);
        InsuranceType t = find(id);
        t.setActive(active);
        return insuranceTypes.save(t);
    }

    /**
     * Supprime un type qu'aucun contrat n'utilise.
     *
     * @param actor administrateur connecté
     * @param id    identifiant du type
     * @return le nom du type supprimé (pour le message)
     * @throws ValidationException si des contrats l'utilisent
     */
    @Transactional
    public String delete(SessionUser actor, Long id) {
        Policy.require(actor, INSURANCE_TYPE_MANAGE);
        InsuranceType t = find(id);
        if (insuranceTypes.isUsedByContract(id)) {
            throw new ValidationException(Map.of("id", "Le type « " + t.getName()
                    + " » est utilisé par des contrats : désactivez-le plutôt que de le supprimer."));
        }
        insuranceTypes.delete(t);
        return t.getName();
    }

    private InsuranceType find(Long id) {
        if (id == null) throw new NotFoundException("Type d'assurance introuvable.");
        return insuranceTypes.findWithGuaranteesById(id)
                .orElseThrow(() -> new NotFoundException("Type d'assurance introuvable."));
    }

    /** Filet de sécurité : mêmes règles que le contrôleur. */
    private static String checkFields(InsuranceTypeRequest req) {
        Map<String, String> errors = new HashMap<>();
        String name = Validation.insuranceTypeName(req.name(), errors);
        Validation.description(req.description(), errors);
        if (req.basePrice() == null || req.basePrice().signum() <= 0) {
            errors.put("basePrice", "Le prix de base doit être un montant positif.");
        }
        if (req.guaranteeIds().isEmpty()) {
            errors.put("guaranteeIds", "Cochez au moins une garantie.");
        }
        if (!errors.isEmpty()) throw new ValidationException(errors);
        return name;
    }

    /** Les garanties cochées ; erreur si l'une d'elles a été supprimée entre-temps. */
    private Set<Guarantee> findGuarantees(Set<Long> ids) {
        Set<Guarantee> result = new HashSet<>();
        for (Long gid : ids) {
            result.add(guarantees.findById(gid).orElseThrow(() -> new ValidationException(
                    Map.of("guaranteeIds", "Une des garanties cochées n'existe plus. Rechargez la page."))));
        }
        return result;
    }

    /** Le nom doit être unique (on ignore le type lui-même lors d'une modification). */
    private void checkNameFree(String name, Long selfId) {
        insuranceTypes.findByName(name)
                .filter(other -> !other.getId().equals(selfId))
                .ifPresent(other -> {
                    throw new ValidationException(Map.of("name", "Un type d'assurance porte déjà ce nom."));
                });
    }
}
