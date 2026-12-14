package ro.uaic.feaa.sdbis.supplychain.facturi.presentation.v1.dto;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import java.io.Serializable;
import java.util.List;
import java.util.UUID;

/**
 * Request payload for bulk transmission of payment orders to bank/Stripe (FIX REST-FAZA-3).
 */
public record BulkTransmiterePlatiRequest(
        @NotEmpty(message = "Lista de ordine de plata nu poate fi vida")
        @Size(min = 1, max = 100, message = "Lotul de transmitere poate contine intre 1 si 100 ordine de plata")
        List<UUID> ordineIds
) implements Serializable {}
