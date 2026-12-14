package ro.uaic.feaa.sdbis.supplychain.calitate.presentation;

import java.util.UUID;

public record InspectieProgramataResponse(
    UUID id,
    String status
) {
    public InspectieProgramataResponse(UUID id) {
        this(id, "Programata");
    }
}
