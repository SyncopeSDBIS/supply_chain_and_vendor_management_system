package ro.uaic.feaa.sdbis.supplychain.facturi.presentation.v1.dto;

import jakarta.validation.constraints.NotBlank;
import java.io.Serializable;

/**
 * Request payload for voiding / cancelling an invoice (FIX REST-FAZA-3).
 */
public record AnulareFacturaRequest(
        @NotBlank(message = "Motivul anularii este obligatoriu")
        String motiv
) implements Serializable {}
