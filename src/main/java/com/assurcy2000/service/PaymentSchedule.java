package com.assurcy2000.service;

import com.assurcy2000.model.Contract;
import com.assurcy2000.model.Payment;
import com.assurcy2000.model.enums.PaymentStatus;
import com.assurcy2000.repository.PaymentRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Échéancier des paiements d'un contrat : une échéance par mois, du début à la fin du contrat,
 * du montant de la prime. Appelé par {@link ContractService} dans sa transaction, à chaque création,
 * modification, renouvellement ou résiliation.
 */
@Service
public class PaymentSchedule {

    private final PaymentRepository payments;

    public PaymentSchedule(PaymentRepository payments) {
        this.payments = payments;
    }

    /**
     * Dates des échéances mensuelles entre deux dates (incluses).
     *
     * @param start date de début du contrat (première échéance)
     * @param end   date de fin du contrat
     * @return les dates des échéances, dans l'ordre
     */
    public static List<LocalDate> dueDates(LocalDate start, LocalDate end) {
        List<LocalDate> dates = new ArrayList<>();
        // plusMonths(i) depuis le début (et pas « date précédente + 1 mois ») : un contrat qui commence
        // le 31 a ses échéances le 31 quand le mois en a un, sinon le dernier jour du mois (28/02, 30/04…).
        for (int i = 0; !start.plusMonths(i).isAfter(end); i++) {
            dates.add(start.plusMonths(i));
        }
        return dates;
    }

    /**
     * Crée les échéances d'un nouveau contrat (rien si la prime est nulle).
     *
     * @param contract contrat qui vient d'être enregistré
     */
    public void generate(Contract contract) {
        if (!hasPremium(contract)) return; // contrainte chk_paiement_montant : montant > 0
        for (LocalDate date : dueDates(contract.getStartDate(), contract.getEndDate())) {
            payments.save(new Payment(contract.getPremium(), date, contract));
        }
    }

    /**
     * Remet les échéances en accord avec le contrat après une modification (dates ou prime) :
     * supprime les échéances non payées qui ne tombent plus dans la période, met à jour le montant
     * de celles en attente, et ajoute celles qui manquent. Les échéances payées ne changent pas.
     *
     * @param contract contrat modifié
     */
    public void resync(Contract contract) {
        Set<LocalDate> wanted = hasPremium(contract)
                ? new HashSet<>(dueDates(contract.getStartDate(), contract.getEndDate()))
                : Set.of();
        Set<LocalDate> covered = new HashSet<>();
        for (Payment p : payments.findByContract(contract.getId())) {
            boolean unpaid = p.getStatus().isUnpaid();
            if (unpaid && !wanted.contains(p.getDueDate())) {
                payments.delete(p);
                continue;
            }
            if (p.getStatus() == PaymentStatus.EN_ATTENTE) {
                p.setAmount(contract.getPremium());
            }
            covered.add(p.getDueDate());
        }
        for (LocalDate date : dueDates(contract.getStartDate(), contract.getEndDate())) {
            if (wanted.contains(date) && !covered.contains(date)) {
                payments.save(new Payment(contract.getPremium(), date, contract));
            }
        }
    }

    /**
     * Annule les échéances non payées après la date de résiliation.
     *
     * @param contract        contrat résilié
     * @param terminationDate date de résiliation
     * @return le nombre d'échéances annulées
     */
    public int cancelAfter(Contract contract, LocalDate terminationDate) {
        int cancelled = 0;
        for (Payment p : payments.findByContract(contract.getId())) {
            if (p.getStatus().isUnpaid() && p.getDueDate().isAfter(terminationDate)) {
                p.setStatus(PaymentStatus.ANNULE);
                cancelled++;
            }
        }
        return cancelled;
    }

    /**
     * Tâche système (voir {@code ContractExpirationJob}) : les échéances en attente dont la date est passée
     * deviennent {@code EN_RETARD}. Était {@code PaymentService.markOverdue} dans la version JEE.
     *
     * @return le nombre d'échéances passées en retard
     */
    @Transactional
    public int markOverdue() {
        return payments.markOverdue(LocalDate.now());
    }

    private static boolean hasPremium(Contract contract) {
        return contract.getPremium() != null && contract.getPremium().compareTo(BigDecimal.ZERO) > 0;
    }
}
