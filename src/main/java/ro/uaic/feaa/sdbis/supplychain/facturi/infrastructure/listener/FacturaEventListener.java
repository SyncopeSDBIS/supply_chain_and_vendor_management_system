package ro.uaic.feaa.sdbis.supplychain.facturi.infrastructure.listener;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import ro.uaic.feaa.sdbis.supplychain.calitate.api.event.FurnizorBlocatPublicEvent;
import ro.uaic.feaa.sdbis.supplychain.comenzi.api.event.ComandaAnulataPublicEvent;
import ro.uaic.feaa.sdbis.supplychain.comenzi.api.event.ComandaReceptionataPublicEvent;
import ro.uaic.feaa.sdbis.supplychain.comenzi.api.event.LotReturnatPublicEvent;
import ro.uaic.feaa.sdbis.supplychain.facturi.application.FacturaApplicationService;
import ro.uaic.feaa.sdbis.supplychain.facturi.application.command.GenereazaNIRCommand;
import ro.uaic.feaa.sdbis.supplychain.facturi.domain.LinieNIR;
import ro.uaic.feaa.sdbis.supplychain.shared.IdComanda;
import ro.uaic.feaa.sdbis.supplychain.shared.IdFurnizor;
import ro.uaic.feaa.sdbis.supplychain.shared.InboxRepo;

import java.time.LocalDate;
import java.util.Collections;

/**
 * Asynchronous / decoupled Event Listener in Facturi Bounded Context (Figure 13).
 * Listens to public events from Comenzi and Calitate and triggers idempotent operations
 * such as automatic NIR generation or payment withholding.
 */
@Component
public class FacturaEventListener {

    private static final Logger log = LoggerFactory.getLogger(FacturaEventListener.class);
    private static final String CONSUMER_ID = "FacturaEventListener";

    private final FacturaApplicationService facturaAppService;
    private final InboxRepo inboxRepo;

    public FacturaEventListener(FacturaApplicationService facturaAppService, InboxRepo inboxRepo) {
        this.facturaAppService = facturaAppService;
        this.inboxRepo = inboxRepo;
    }

    @Async("domainEventsTaskExecutor")
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onComandaReceptionata(ComandaReceptionataPublicEvent event) {
        if (!inboxRepo.incearcaInregistrareInTranzactie(CONSUMER_ID, event.eventId())) {
            log.info("[FacturaEventListener] Event {} already claimed/processed, skipping (Idempotent Inbox).", event.eventId());
            return;
        }

        String numarNIR = "NIR-" + event.comandaId().getValue().toString().substring(0, 8).toUpperCase()
            + "-" + event.lotId().getValue().toString().substring(0, 4).toUpperCase();

        LinieNIR linie = new LinieNIR(
            event.lotId(), event.material(), event.cantitatePrimita(), event.unitateMasura()
        );
        GenereazaNIRCommand cmd = new GenereazaNIRCommand(
            numarNIR,
            event.comandaId(),
            event.eventId(),
            LocalDate.now(),
            Collections.singletonList(linie)
        );

        facturaAppService.genereazaNIR(cmd);
        log.info("[FacturaEventListener] Successfully generated NIR {} for order {}", numarNIR, event.comandaId().getValue());
    }

    @Async("domainEventsTaskExecutor")
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onComandaAnulata(ComandaAnulataPublicEvent event) {
        if (!inboxRepo.incearcaInregistrareInTranzactie(CONSUMER_ID, event.eventId())) return;

        facturaAppService.blocheazaFacturiComandaAnulata(IdComanda.of(event.comandaId()));
        log.info("[FacturaEventListener] Cancelled invoices for cancelled order {}", event.comandaId());
    }

    @Async("domainEventsTaskExecutor")
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onFurnizorBlocat(FurnizorBlocatPublicEvent event) {
        if (!inboxRepo.incearcaInregistrareInTranzactie(CONSUMER_ID, event.eventId())) return;

        facturaAppService.blocheazaPlatiFurnizor(IdFurnizor.of(event.furnizorId()));
        log.info("[FacturaEventListener] Blocked payments for blocked supplier {}", event.furnizorId());
    }

    @Async("domainEventsTaskExecutor")
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onLotReturnat(LotReturnatPublicEvent event) {
        if (!inboxRepo.incearcaInregistrareInTranzactie(CONSUMER_ID, event.eventId())) return;

        log.info("[FacturaEventListener] Lot {} returned to supplier {} for order {}. Flagging for credit/debit adjustment.",
            event.lotId(), event.furnizorId(), event.comandaId());
    }
}
