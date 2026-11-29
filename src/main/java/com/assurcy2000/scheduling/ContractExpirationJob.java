package com.assurcy2000.scheduling;

import com.assurcy2000.service.ContractService;
import com.assurcy2000.service.PaymentSchedule;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.concurrent.TimeUnit;

/**
 * Tâche automatique, toutes les heures (remplace {@code ContractExpirationListener}) :
 * <ol>
 *   <li>les échéances dépassées passent {@code EN_RETARD} ;</li>
 *   <li>les contrats dont la date de fin est passée passent {@code EXPIRE}.</li>
 * </ol>
 * Avant, il fallait créer et arrêter soi-même un {@code ScheduledExecutorService} dans un listener.
 * Maintenant, {@code @Scheduled} suffit : Spring lance la méthode au démarrage puis toutes les 60 minutes
 * (il faut {@code @EnableScheduling} sur {@code AssurCy2000Application}), et l'arrête avec l'application.
 */
@Component
public class ContractExpirationJob {

    private static final Logger LOG = LoggerFactory.getLogger(ContractExpirationJob.class);

    private final ContractService contractService;
    private final PaymentSchedule paymentSchedule;

    public ContractExpirationJob(ContractService contractService, PaymentSchedule paymentSchedule) {
        this.contractService = contractService;
        this.paymentSchedule = paymentSchedule;
    }

    /**
     * Les deux étapes sont dans des {@code try} séparés : si l'une échoue (ex. base momentanément
     * indisponible), l'autre est quand même tentée, et l'erreur est écrite dans les logs.
     * Chaque appel de service ouvre sa propre transaction.
     */
    @Scheduled(initialDelay = 0, fixedRate = 60, timeUnit = TimeUnit.MINUTES)
    public void run() {
        try {
            // Avant l'expiration : les échéances dépassées d'un contrat qui expire aujourd'hui passent bien en retard
            int late = paymentSchedule.markOverdue();
            if (late > 0) LOG.info("{} échéance(s) passée(s) en EN_RETARD.", late);
        } catch (RuntimeException e) {
            LOG.warn("Échec du passage en retard des échéances", e);
        }
        try {
            int expired = contractService.expireEndedContracts();
            if (expired > 0) LOG.info("{} contrat(s) passé(s) en EXPIRE.", expired);
        } catch (RuntimeException e) {
            LOG.warn("Échec de l'expiration automatique des contrats", e);
        }
    }
}
