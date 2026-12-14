package ro.uaic.feaa.sdbis.supplychain.comenzi.application.command;

import ro.uaic.feaa.sdbis.supplychain.shared.IdComanda;
import java.time.LocalDate;

/**
 * Command for editing an order in Created state (UC2).
 */
public record EditeazaComandaCommand(
    IdComanda comandaId,
    LocalDate dataLivrareCeruta,
    String depozit
) {}
