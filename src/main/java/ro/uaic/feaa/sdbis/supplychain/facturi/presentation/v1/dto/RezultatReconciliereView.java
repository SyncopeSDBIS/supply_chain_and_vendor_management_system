package ro.uaic.feaa.sdbis.supplychain.facturi.presentation.v1.dto;

import java.io.Serializable;
import java.math.BigDecimal;
import java.util.UUID;

/**
 * Detailed 3-Way Matching reconciliation result view (FIX REST-FAZA-3).
 */
public record RezultatReconciliereView(
        UUID facturaId,
        String statusReconciliere,
        BigDecimal totalFacturat,
        BigDecimal totalComandat,
        BigDecimal diferentaPret,
        BigDecimal diferentaCantitate,
        boolean conform,
        String detalii
) implements Serializable {}
