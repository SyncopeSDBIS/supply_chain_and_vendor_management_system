package ro.uaic.feaa.sdbis.supplychain.comenzi.presentation.v1.dto;

import java.io.Serializable;
import java.time.LocalDate;

/**
 * Request payload for partial modification (PATCH) of purchase order details (FIX REST-P1-04).
 */
public record ModificareComandaRequest(
        LocalDate dataLivrareCeruta,
        String depozit
) implements Serializable {}
