package ro.uaic.feaa.sdbis.supplychain.facturi.presentation.v1.dto;

import jakarta.validation.constraints.NotBlank;
import java.io.Serializable;

/**
 * Request payload for blocking payments to a disputed supplier (FIX REST-FAZA-3).
 */
public record BlocarePlatiRequest(
        @NotBlank(message = "Motivul blocarii platilor este obligatoriu")
        String motiv
) implements Serializable {}
