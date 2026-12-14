package ro.uaic.feaa.sdbis.supplychain.facturi.application.command;

import java.util.UUID;

/**
 * Command for recording bank payment rejection (I7a).
 */
public record RespingereBancaCommand(UUID ordinId, String motiv) {}
