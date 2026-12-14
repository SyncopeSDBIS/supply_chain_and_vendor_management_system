package ro.uaic.feaa.sdbis.supplychain.comenzi.application.command;

import ro.uaic.feaa.sdbis.supplychain.shared.IdComanda;
import ro.uaic.feaa.sdbis.supplychain.shared.IdFurnizor;

/**
 * Command for redirecting order to an alternative supplier upon expiry of the 48h inactivity window (UC5x).
 */
public record RedirectioneazaComandaCommand(
    IdComanda comandaId,
    IdFurnizor nouFurnizorId,
    String motiv
) {}
