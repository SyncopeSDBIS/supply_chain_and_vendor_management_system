package ro.uaic.feaa.sdbis.supplychain.comenzi.application.command;

import ro.uaic.feaa.sdbis.supplychain.shared.IdComanda;

/**
 * Command for deleting/cancelling an order prior to dispatch (UC3).
 */
public record StergeComandaCommand(
    IdComanda comandaId,
    String motiv
) {}
