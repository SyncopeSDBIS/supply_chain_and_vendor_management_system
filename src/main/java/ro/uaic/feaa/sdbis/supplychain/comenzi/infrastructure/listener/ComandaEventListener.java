package ro.uaic.feaa.sdbis.supplychain.comenzi.infrastructure.listener;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import ro.uaic.feaa.sdbis.supplychain.calitate.api.event.VerdictInspectiePublicEvent;
import ro.uaic.feaa.sdbis.supplychain.comenzi.application.ComandaApplicationService;
import ro.uaic.feaa.sdbis.supplychain.comenzi.domain.RezultatCalitateLot;
import ro.uaic.feaa.sdbis.supplychain.shared.InboxRepo;

/**
 * Asynchronous Event Listener for Comenzi Bounded Context (Figure 1 Context Map).
 * Acts as Anti-Corruption Layer (ACL) receiving VerdictInspectiePublicEvent from Calitate
 * and applying state transition onto the lot (Eliberat in stoc / Respins).
 */
@Component
public class ComandaEventListener {

    private static final Logger log = LoggerFactory.getLogger(ComandaEventListener.class);
    private static final String CONSUMER_ID = "ComandaEventListener";

    private final ComandaApplicationService comandaAppService;
    private final InboxRepo inboxRepo;

    public ComandaEventListener(ComandaApplicationService comandaAppService, InboxRepo inboxRepo) {
        this.comandaAppService = comandaAppService;
        this.inboxRepo = inboxRepo;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onVerdictInspectie(VerdictInspectiePublicEvent event) {
        if (!inboxRepo.incearcaInregistrareInTranzactie(CONSUMER_ID, event.eventId())) {
            log.info("[ComandaEventListener] Event {} already claimed/processed, skipping (Idempotent Inbox).", event.eventId());
            return;
        }

        RezultatCalitateLot rezultat = event.conforma()
            ? RezultatCalitateLot.Conform
            : RezultatCalitateLot.Neconform;

        comandaAppService.aplicaVerdictInspectie(event.comandaId(), event.lotId(), rezultat);
        log.info("[ComandaEventListener] Applied quality inspection verdict {} on lot {} of order {}",
            rezultat, event.lotId().getValue(), event.comandaId().getValue());
    }
}
