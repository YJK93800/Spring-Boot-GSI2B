package com.assurcy2000.repository;

import com.assurcy2000.model.Payment;
import com.assurcy2000.model.enums.ContractStatus;
import com.assurcy2000.model.enums.PaymentStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * Accès aux paiements ({@link Payment}). Remplace {@code PaymentDao}.
 * <p>
 * Les requêtes de lecture chargent aussi le contrat et son client ({@code join fetch}) :
 * les pages les affichent après la fin de la transaction.
 */
public interface PaymentRepository extends JpaRepository<Payment, Long> {

    /** Début des requêtes de lecture : paiement + contrat + client. */
    String SELECT = "select p from Payment p join fetch p.contract c join fetch c.client cl";

    /**
     * Paiement avec son contrat et son client (remplace {@code PaymentDao.findById}).
     *
     * @param id identifiant du paiement
     * @return le paiement, ou vide s'il n'existe pas
     */
    @Query(SELECT + " where p.id = :id")
    Optional<Payment> findWithDetailsById(@Param("id") Long id);

    /**
     * Tous les paiements, de l'échéance la plus lointaine à la plus proche (remplace {@code PaymentDao.findAll}).
     *
     * @return tous les paiements
     */
    @Query(SELECT + " order by p.dueDate desc, p.id desc")
    List<Payment> findAllWithDetails();

    /**
     * Nombre de paiements d'un client, sans les charger. Requête générée d'après le nom
     * ({@code contract.client.id}).
     *
     * @param clientId identifiant du client
     * @return le nombre de paiements
     */
    long countByContractClientId(Long clientId);

    /**
     * Échéances non payées dues au plus tard à une date, par date puis numéro de contrat
     * (liste « à encaisser » de l'agent).
     *
     * @param unpaid statuts non payés ({@link PaymentStatus#UNPAID})
     * @param until  date limite incluse
     * @return les échéances, avec leur contrat et le client
     */
    @Query(SELECT + " where p.status in (:unpaid) and p.dueDate <= :until order by p.dueDate, c.number")
    List<Payment> findByStatusInDueUntil(@Param("unpaid") Collection<PaymentStatus> unpaid,
                                         @Param("until") LocalDate until);

    /**
     * Échéances non payées (en attente ou en retard) dues au plus tard à {@code until}.
     *
     * @param until date limite incluse
     * @return les échéances à encaisser
     */
    default List<Payment> findUnpaidDueUntil(LocalDate until) {
        return findByStatusInDueUntil(PaymentStatus.UNPAID, until);
    }

    /**
     * Paiements d'un client, de l'échéance la plus lointaine à la plus proche.
     *
     * @param clientId identifiant du client
     * @return les paiements, avec leur contrat et le client
     */
    @Query(SELECT + " where cl.id = :clientId order by p.dueDate desc, p.id desc")
    List<Payment> findByClient(@Param("clientId") Long clientId);

    /**
     * Échéances d'un contrat, de la plus proche à la plus lointaine.
     *
     * @param contractId identifiant du contrat
     * @return les échéances du contrat
     */
    @Query(SELECT + " where c.id = :contractId order by p.dueDate")
    List<Payment> findByContract(@Param("contractId") Long contractId);

    /**
     * Passe en {@code late} les échéances {@code pending} dépassées des contrats {@code running}.
     * Utiliser plutôt {@link #markOverdue(LocalDate)}.
     *
     * @return le nombre d'échéances modifiées
     */
    @Modifying
    @Query("update Payment p set p.status = :late"
            + " where p.status = :pending and p.dueDate < :today"
            + " and p.contract.id in (select c.id from Contract c where c.status in (:running))")
    int markOverdueWhere(@Param("late") PaymentStatus late, @Param("pending") PaymentStatus pending,
                         @Param("today") LocalDate today, @Param("running") Collection<ContractStatus> running);

    /**
     * Les échéances en attente dont la date est passée, sur un contrat actif ou suspendu, deviennent
     * {@code EN_RETARD}.
     *
     * @param today date du jour
     * @return le nombre d'échéances passées en retard
     */
    default int markOverdue(LocalDate today) {
        return markOverdueWhere(PaymentStatus.EN_RETARD, PaymentStatus.EN_ATTENTE, today,
                List.of(ContractStatus.ACTIF, ContractStatus.SUSPENDU));
    }
}
