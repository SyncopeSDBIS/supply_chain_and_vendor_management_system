package ro.uaic.feaa.sdbis.supplychain.comenzi.presentation.v1.dto;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;

import java.io.Serializable;
import java.util.List;
import java.util.UUID;

/**
 * Payload for bulk approval of purchase orders within user authority limits (FIX REST-FAZA-3).
 */
public record BulkAprobareComenziRequest(
        @NotEmpty(message = "Lista de identificatori de comenzi nu poate fi vida")
        @Size(min = 1, max = 100, message = "Lotul de aprobare poate contine intre 1 si 100 comenzi")
        List<UUID> comenziIds
) implements Serializable {}
