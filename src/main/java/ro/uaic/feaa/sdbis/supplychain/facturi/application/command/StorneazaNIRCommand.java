package ro.uaic.feaa.sdbis.supplychain.facturi.application.command;

import java.util.UUID;

/**
 * Command for reversing a Goods Receipt Note - NIR (I4).
 */
public record StorneazaNIRCommand(UUID nirId, String motiv) {}
