package ro.uaic.feaa.sdbis.supplychain.calitate.domain.event;

import ro.uaic.feaa.sdbis.supplychain.shared.DomainEvent;
import ro.uaic.feaa.sdbis.supplychain.shared.IdComanda;
import ro.uaic.feaa.sdbis.supplychain.shared.IdFurnizor;
import ro.uaic.feaa.sdbis.supplychain.shared.IdLot;

import java.time.Instant;
import java.util.UUID;

/**
 * Event published when a lot is exempt from physical AQL inspection
 * (e.g., class A supplier with flawless history per Figure 1, Table 1.3, and Figure 20 from Project_OOAD.docx).
 */
public record LotScutitDeInspectieEvent(
    UUID eventId,
    Instant occurredOn,
    IdLot lotId,
    IdComanda comandaId,
    IdFurnizor furnizorId,
    String motiv
) implements DomainEvent {}
