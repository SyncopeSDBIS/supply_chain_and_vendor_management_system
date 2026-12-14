package ro.uaic.feaa.sdbis.supplychain.shared;

import java.time.Instant;
import java.util.UUID;

/**
 * Port for idempotency verification during event consumption (Idempotent Inbox pattern).
 * Supports per-consumer tracking for event processing.
 */
public interface InboxRepo {
    boolean existaEveniment(UUID eventId);
    void marcheazaProcesat(UUID eventId);

    boolean existaEveniment(String consumer, UUID eventId);
    void marcheazaProcesat(String consumer, UUID eventId);

    boolean incearcaInregistrare(UUID eventId);
    boolean incearcaInregistrare(String consumer, UUID eventId);
    boolean incearcaInregistrareInTranzactie(String consumer, UUID eventId);

    int purgeProcessedEventsOlderThan(Instant cutoff);
}
