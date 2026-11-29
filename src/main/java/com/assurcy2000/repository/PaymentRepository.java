package com.assurcy2000.repository;

import com.assurcy2000.model.Payment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

/**
 * Accès aux paiements ({@link Payment}). Remplacera {@code PaymentDao}.
 * <p>
 * Pour l'instant, seulement ce dont le tableau de bord du client a besoin. À compléter avec les autres
 * requêtes de {@code PaymentDao} lors de la migration des paiements.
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
}
