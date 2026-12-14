package ro.uaic.feaa.sdbis.supplychain.facturi.presentation.v1.dto;

import java.io.Serializable;
import java.math.BigDecimal;

/**
 * Treasury cashflow projection view across due-date horizons (FIX REST-FAZA-3).
 */
public record CashflowPrognozaView(
        BigDecimal totalScadent7Zile,
        BigDecimal totalScadent14Zile,
        BigDecimal totalScadent30Zile,
        BigDecimal totalScadent60Zile,
        BigDecimal totalScadentPeste60Zile,
        int numarFacturiScadente
) implements Serializable {}
