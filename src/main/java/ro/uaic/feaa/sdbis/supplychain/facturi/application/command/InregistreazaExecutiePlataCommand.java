package ro.uaic.feaa.sdbis.supplychain.facturi.application.command;

import java.util.UUID;

/**
 * Command for recording bank payment execution result (I7, I7b).
 */
public record InregistreazaExecutiePlataCommand(UUID ordinId) {}
