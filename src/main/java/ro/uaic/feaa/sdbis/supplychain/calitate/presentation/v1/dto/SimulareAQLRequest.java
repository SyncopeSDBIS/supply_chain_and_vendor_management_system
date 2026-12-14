package ro.uaic.feaa.sdbis.supplychain.calitate.presentation.v1.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import ro.uaic.feaa.sdbis.supplychain.calitate.domain.Calificativ;

import java.io.Serializable;

/**
 * Request DTO for ISO 2859-1 AQL plan calculation simulation (FIX REST-FAZA-3).
 */
public record SimulareAQLRequest(
        @NotNull(message = "Calificativul este obligatoriu (A, B, C, D)")
        Calificativ calificativ,

        @Positive(message = "Marimea lotului trebuie sa fie strict pozitiva")
        int marimeLot
) implements Serializable {}
