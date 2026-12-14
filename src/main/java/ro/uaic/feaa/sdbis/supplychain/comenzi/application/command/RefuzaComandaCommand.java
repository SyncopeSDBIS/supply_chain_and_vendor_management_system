package ro.uaic.feaa.sdbis.supplychain.comenzi.application.command;

import ro.uaic.feaa.sdbis.supplychain.shared.IdComanda;

/**
 * Command whereby supplier refuses procurement order (UC5).
 */
public record RefuzaComandaCommand(
    IdComanda comandaId,
    String motiv
) {}
