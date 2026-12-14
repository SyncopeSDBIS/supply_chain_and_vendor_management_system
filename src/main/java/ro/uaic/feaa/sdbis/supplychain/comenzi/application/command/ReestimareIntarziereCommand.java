package ro.uaic.feaa.sdbis.supplychain.comenzi.application.command;

import ro.uaic.feaa.sdbis.supplychain.shared.IdComanda;
import java.time.LocalDate;

/**
 * Command for re-estimating delivery date upon delay notified by supplier (UC6y).
 */
public record ReestimareIntarziereCommand(
    IdComanda comandaId,
    LocalDate nouaDataLivrare,
    String motiv
) {}
