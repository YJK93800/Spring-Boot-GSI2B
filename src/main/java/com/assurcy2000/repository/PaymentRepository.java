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

/**
 * Accès aux paiements ({@link Payment}). Remplacera {@code PaymentDao}.
 * <p>
 * Pour l'instant, ce dont ont besoin le tableau de bord du client et l'échéancier des contrats
 * ({@code PaymentSchedule}). À compléter avec les autres requêtes de {@code PaymentDao}
 * ({@code findById} avec contrat et client, {@code findAll}, {@code countByClient}, {@code findUnpaidDueUntil})
 * lors de la migration des paiements.
 */
public interface PaymentRepository extends JpaRepository<Payment, Long> {

    /** Début des requêtes de lecture : paiement + contrat + client. */
    String SELECT = "select p from Payment p join fetch p.contract c join fetch c.client cl";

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
