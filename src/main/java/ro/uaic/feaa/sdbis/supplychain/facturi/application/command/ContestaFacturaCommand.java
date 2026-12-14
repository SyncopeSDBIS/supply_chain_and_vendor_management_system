package ro.uaic.feaa.sdbis.supplychain.facturi.application.command;

import java.util.UUID;

/**
 * Command for disputing a supplier invoice (I3d).
 */
public record ContestaFacturaCommand(UUID facturaId, String motiv) {}
