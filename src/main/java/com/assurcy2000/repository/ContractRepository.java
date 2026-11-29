package com.assurcy2000.repository;

import com.assurcy2000.dto.request.ContractSearchRequest;
import com.assurcy2000.model.Contract;
import com.assurcy2000.model.enums.ContractStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.Collection;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * Accès aux contrats ({@link Contract}). Remplace {@code ContractDao}.
 * <p>
 * Les requêtes de lecture chargent le client, le type d'assurance et l'agent ({@code join fetch}) :
 * les pages les affichent après la fin de la transaction (sinon {@code LazyInitializationException}).
 */
public interface ContractRepository extends JpaRepository<Contract, Long> {

    /** Début des requêtes de lecture : contrat + client + type d'assurance + agent (facultatif). */
    String SELECT = "select c from Contract c join fetch c.client cl join fetch c.insuranceType t left join fetch c.agent a";

    /**
     * Contrat avec ses garanties, les garanties proposées par son type et le contrat qu'il renouvelle :
     * les pages de détail et de modification les affichent (remplace {@code ContractDao.findById}).
     *
     * @param id identifiant du contrat
     * @return le contrat, ou vide s'il n'existe pas
     */
    @Query(SELECT + " left join fetch c.guarantees left join fetch t.guarantees left join fetch c.previousContract"
            + " where c.id = :id")
    Optional<Contract> findWithDetailsById(@Param("id") Long id);

    /**
     * Tous les contrats, du plus récent (date de début) au plus ancien (remplace {@code ContractDao.findAll}).
     *
     * @return tous les contrats
     */
    @Query(SELECT + " order by c.startDate desc")
    List<Contract> findAllWithDetails();

    /**
     * Contrats d'un client ayant un statut donné, du plus récent au plus ancien.
     *
     * @param clientId identifiant du client
     * @param status   statut recherché (ex. {@link ContractStatus#ACTIF})
     * @return les contrats, avec leur client, leur type d'assurance et leur agent
     */
    @Query(SELECT + " where cl.id = :clientId and c.status = :status order by c.startDate desc")
    List<Contract> findByClientAndStatus(@Param("clientId") Long clientId, @Param("status") ContractStatus status);

    /**
     * Tous les contrats d'un client, du plus récent (date de début) au plus ancien.
     *
     * @param clientId identifiant du client
     * @return les contrats, avec leur client, leur type d'assurance et leur agent
     */
    @Query(SELECT + " where cl.id = :clientId order by c.startDate desc")
    List<Contract> findByClient(@Param("clientId") Long clientId);

    /**
     * Contrats d'un client avec leurs garanties (une seule requête), du plus récent au plus ancien.
     *
     * @param clientId identifiant du client
     * @param statuses statuts retenus
     * @return les contrats, avec leur client, leur type d'assurance, leur agent et leurs garanties
     */
    @Query(SELECT + " left join fetch c.guarantees"
            + " where cl.id = :clientId and c.status in (:statuses) order by c.startDate desc")
    List<Contract> findByClientWithGuarantees(@Param("clientId") Long clientId,
                                              @Param("statuses") Collection<ContractStatus> statuses);

    /**
     * Contrat issu du renouvellement d'un contrat, s'il existe.
     *
     * @param previousId identifiant du contrat renouvelé
     * @return le contrat de renouvellement, ou vide
     */
    @Query(SELECT + " where c.previousContract.id = :id")
    Optional<Contract> findRenewalOf(@Param("id") Long previousId);

    /**
     * Plus grand numéro de contrat commençant par le préfixe, pour calculer le suivant.
     *
     * @param prefix début du numéro (ex. {@code "CTR-2026-"})
     * @return le plus grand numéro, ou vide s'il n'y en a pas encore
     */
    // Tri sur la valeur numérique du compteur, pas sur le texte : avec des largeurs différentes
    // (ex. "CTR-2026-0002" des données de démo et "CTR-2026-000003"), max() sur le texte se trompe
    // et renverrait toujours le même numéro suivant (doublon sur la colonne UNIQUE).
    @Query("select c.number from Contract c where c.number like concat(:prefix, '%')"
            + " order by cast(substring(c.number, length(:prefix) + 1) as Integer) desc limit 1")
    Optional<String> findMaxNumberWithPrefix(@Param("prefix") String prefix);

    // ---------------------------------------------------------------- recherche de l'agent

    /**
     * Recherche avec des critères facultatifs : un paramètre {@code null} ne filtre pas.
     * Utiliser plutôt {@link #search(ContractSearchRequest)}.
     *
     * @param pattern motif {@code like} en minuscules (ex. {@code "%dupont%"}), ou {@code null}
     * @param status  statut, ou {@code null}
     * @param typeId  type d'assurance, ou {@code null}
     * @return les contrats trouvés, du plus récent au plus ancien
     */
    @Query(SELECT + """
             where (:pattern is null
                    or lower(c.number) like :pattern
                    or lower(cl.lastName) like :pattern
                    or lower(cl.firstName) like :pattern
                    or lower(cl.email) like :pattern
                    or lower(concat(cl.firstName, ' ', cl.lastName)) like :pattern)
               and (:status is null or c.status = :status)
               and (:typeId is null or t.id = :typeId)
             order by c.startDate desc
            """)
    List<Contract> searchBy(@Param("pattern") String pattern, @Param("status") ContractStatus status,
                            @Param("typeId") Long typeId);

    /**
     * Recherche par mot-clé (numéro, nom, prénom ou email du client), statut et type d'assurance.
     * Remplace {@code ContractDao.search}, qui construisait la requête HQL morceau par morceau.
     *
     * @param criteria critères ; un critère vide est ignoré
     * @return les contrats trouvés, du plus récent au plus ancien
     */
    default List<Contract> search(ContractSearchRequest criteria) {
        String keyword = criteria.keyword() == null ? "" : criteria.keyword().trim().toLowerCase();
        return searchBy(keyword.isEmpty() ? null : "%" + keyword + "%", criteria.status(), criteria.insuranceTypeId());
    }

    // ---------------------------------------------------------------- compteurs

    /**
     * Lignes (id du client, nombre de contrats) ; utiliser plutôt {@link #countByClient}.
     *
     * @return une ligne par client qui a au moins un contrat
     */
    @Query("select c.client.id, count(c) from Contract c group by c.client.id")
    List<Object[]> countGroupedByClient();

    /**
     * Nombre de contrats de chaque client, en une seule requête (liste des clients de l'agent).
     *
     * @return id du client → nombre de contrats (les clients sans contrat sont absents)
     */
    default Map<Long, Long> countByClient() {
        return countGroupedByClient().stream()
                .collect(Collectors.toMap(row -> (Long) row[0], row -> (Long) row[1]));
    }

    /**
     * Nombre de garanties différentes couvertes par les contrats d'un client.
     *
     * @param clientId identifiant du client
     * @param statuses statuts des contrats retenus
     * @return le nombre de garanties distinctes
     */
    @Query("select count(distinct g.id) from Contract c join c.guarantees g"
            + " where c.client.id = :clientId and c.status in (:statuses)")
    long countDistinctGuaranteesOfClient(@Param("clientId") Long clientId,
                                         @Param("statuses") Collection<ContractStatus> statuses);

    /**
     * Lignes (statut, nombre) ; utiliser plutôt {@link #countByStatus}.
     *
     * @return une ligne par statut présent en base
     */
    @Query("select c.status, count(c) from Contract c group by c.status")
    List<Object[]> countGroupedByStatus();

    /**
     * Nombre de contrats par statut ; chaque statut est présent, à 0 au besoin.
     *
     * @return nombre de contrats pour chaque statut
     */
    default Map<ContractStatus, Long> countByStatus() {
        Map<ContractStatus, Long> result = new EnumMap<>(ContractStatus.class);
        for (ContractStatus status : ContractStatus.values()) result.put(status, 0L);
        for (Object[] row : countGroupedByStatus()) result.put((ContractStatus) row[0], (Long) row[1]);
        return result;
    }

    // ---------------------------------------------------------------- expiration automatique

    /**
     * Passe en {@code expired} les contrats ayant un des statuts {@code running} dont la date de fin est passée.
     * Utiliser plutôt {@link #expireEndedBefore(LocalDate)}.
     * <p>
     * {@code @Modifying} : requête de mise à jour ({@code update}) et non de lecture ; à appeler
     * dans une transaction ({@code @Transactional} du service).
     *
     * @return le nombre de contrats modifiés
     */
    @Modifying
    @Query("update Contract c set c.status = :expired where c.status in (:running) and c.endDate < :today")
    int expireWhere(@Param("expired") ContractStatus expired, @Param("running") Collection<ContractStatus> running,
                    @Param("today") LocalDate today);

    /**
     * Les contrats actifs ou suspendus dont la date de fin est avant {@code today} deviennent {@code EXPIRE}.
     *
     * @param today date du jour
     * @return le nombre de contrats expirés
     */
    default int expireEndedBefore(LocalDate today) {
        return expireWhere(ContractStatus.EXPIRE, List.of(ContractStatus.ACTIF, ContractStatus.SUSPENDU), today);
    }
}
