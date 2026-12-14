package ro.uaic.feaa.sdbis.supplychain.calitate.presentation.v1.dto;

import java.io.Serializable;
import java.math.BigDecimal;

/**
 * Response DTO for AQL inspection sampling simulation (FIX REST-FAZA-3).
 */
public record PlanAQLResponse(
        String regimInspectie,
        BigDecimal nivelAQL,
        int dimensiuneEsantion,
        int numarAcceptare,
        int numarRespingere
) implements Serializable {}
