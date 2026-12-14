package ro.uaic.feaa.sdbis.supplychain.comenzi.presentation.v1.dto;

import jakarta.validation.constraints.NotNull;
import java.io.Serializable;
import java.time.LocalDate;

/**
 * Request payload for supplier order confirmation (FIX REST-FAZA-3).
 */
public record ConfirmaComandaRequest(
        @NotNull(message = "Data promisa este obligatorie")
        LocalDate dataPromisa
) implements Serializable {}
