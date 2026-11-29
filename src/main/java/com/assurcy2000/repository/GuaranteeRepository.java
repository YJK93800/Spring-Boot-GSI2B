package com.assurcy2000.repository;

import com.assurcy2000.model.Guarantee;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Accès au catalogue des garanties ({@link Guarantee}). Remplace {@code GuaranteeDao}.
 */
public interface GuaranteeRepository extends JpaRepository<Guarantee, Long> {

    /**
     * Requête générée d'après le nom ({@code where g.name = ?}).
     *
     * @param name nom de la garantie
     * @return la garantie, ou vide
     */
    Optional<Guarantee> findByName(String name);

    /**
     * Toutes les garanties, par nom (remplace {@code findAllOrderByName}).
     *
     * @return toutes les garanties
     */
    List<Guarantee> findAllByOrderByNameAsc();

    /**
     * Garanties actives, par nom (remplace {@code findAllActive}).
     *
     * @return les garanties actives
     */
    List<Guarantee> findByActiveTrueOrderByNameAsc();

    /**
     * Garanties proposées par un type d'assurance, par nom.
     *
     * @param insuranceTypeId identifiant du type
     * @return les garanties du type
     */
    @Query("select g from InsuranceType t join t.guarantees g where t.id = :id order by g.name")
    List<Guarantee> findByInsuranceType(@Param("id") Long insuranceTypeId);

    /**
     * @param guaranteeId identifiant de la garantie
     * @return le nombre de contrats qui contiennent cette garantie
     */
    @Query("select count(c) from Contract c join c.guarantees g where g.id = :id")
    long countContractsWithGuarantee(@Param("id") Long guaranteeId);

    /**
     * @param guaranteeId identifiant de la garantie
     * @return {@code true} si au moins un contrat contient cette garantie
     */
    default boolean isUsedInContract(Long guaranteeId) {
        return countContractsWithGuarantee(guaranteeId) > 0;
    }

    /**
     * Lignes (id de la garantie, nombre de contrats) ; utiliser plutôt {@link #countContractsByGuarantee}.
     *
     * @return une ligne par garantie utilisée par au moins un contrat
     */
    @Query("select g.id, count(c) from Contract c join c.guarantees g group by g.id")
    List<Object[]> countContractsGroupedByGuarantee();

    /**
     * @return id de la garantie → nombre de contrats (les garanties sans contrat sont absentes)
     */
    default Map<Long, Long> countContractsByGuarantee() {
        Map<Long, Long> result = new HashMap<>();
        countContractsGroupedByGuarantee().forEach(row -> result.put((Long) row[0], (Long) row[1]));
        return result;
    }
}
