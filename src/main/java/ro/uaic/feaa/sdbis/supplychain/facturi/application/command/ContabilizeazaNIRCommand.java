package ro.uaic.feaa.sdbis.supplychain.facturi.application.command;

import java.util.UUID;

/**
 * Command for accounting Goods Receipt Note - NIR (I4).
 */
public record ContabilizeazaNIRCommand(UUID nirId) {}
