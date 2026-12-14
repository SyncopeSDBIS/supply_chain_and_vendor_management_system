package ro.uaic.feaa.sdbis.supplychain.facturi.application.command;

import java.util.UUID;

/**
 * Command for payment order approval by Second Approver (I5b)
 * sau de catre Ofiterul Financiar.
 */
public record AprobaOrdinCommand(UUID ordinId, UUID aprobatorId) {}
