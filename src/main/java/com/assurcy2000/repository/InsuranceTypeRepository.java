package com.assurcy2000.repository;

import com.assurcy2000.model.InsuranceType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Accès aux types d'assurance ({@link InsuranceType}). Remplace {@code InsuranceTypeDao}.
 * <p>
 * Les lectures chargent aussi les garanties proposées par le type ({@code join fetch}) :
 * le formulaire de contrat et la page d'administration les affichent.
 */
public interface InsuranceTypeRepository extends JpaRepository<InsuranceType, Long> {

    /**
     * Type avec ses garanties (remplace {@code InsuranceTypeDao.findById}).
     *
     * @param id identifiant du type
     * @return le type, ou vide s'il n'existe pas
     */
    @Query("select t from InsuranceType t left join fetch t.guarantees where t.id = :id")
    Optional<InsuranceType> findWithGuaranteesById(@Param("id") Long id);

    /**
     * Tous les types avec leurs garanties, par nom (remplace {@code InsuranceTypeDao.findAll}).
     *
     * @return tous les types
     */
    @Query("select t from InsuranceType t left join fetch t.guarantees order by t.name")
    List<InsuranceType> findAllWithGuarantees();

    /**
     * Types actifs avec leurs garanties, par nom (ceux qu'on peut choisir pour un nouveau contrat).
     *
     * @return les types actifs
     */
    @Query("select t from InsuranceType t left join fetch t.guarantees where t.active = true order by t.name")
    List<InsuranceType> findAllActiveWithGuarantees();

    /**
     * Requête générée d'après le nom ({@code where t.name = ?}).
     *
     * @param name nom du type
     * @return le type, ou vide
     */
    Optional<InsuranceType> findByName(String name);

    /**
     * Lignes (id du type, nombre de contrats) ; utiliser plutôt {@link #countContractsByType}.
     *
     * @return une ligne par type utilisé par au moins un contrat
     */
    @Query("select c.insuranceType.id, count(c) from Contract c group by c.insuranceType.id")
    List<Object[]> countContractsGroupedByType();

    /**
     * @return id du type → nombre de contrats (les types sans contrat sont absents)
     */
    default Map<Long, Long> countContractsByType() {
        Map<Long, Long> result = new HashMap<>();
        countContractsGroupedByType().forEach(row -> result.put((Long) row[0], (Long) row[1]));
        return result;
    }

    /**
     * @param insuranceTypeId identifiant du type
     * @return le nombre de contrats qui utilisent ce type
     */
    @Query("select count(c) from Contract c where c.insuranceType.id = :id")
    long countContractsOfType(@Param("id") Long insuranceTypeId);

    /**
     * @param insuranceTypeId identifiant du type
     * @return {@code true} si au moins un contrat utilise ce type
     */
    default boolean isUsedByContract(Long insuranceTypeId) {
        return countContractsOfType(insuranceTypeId) > 0;
    }
}
