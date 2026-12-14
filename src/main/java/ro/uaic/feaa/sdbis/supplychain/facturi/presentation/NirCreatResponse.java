package ro.uaic.feaa.sdbis.supplychain.facturi.presentation;

import java.util.UUID;

public record NirCreatResponse(
    UUID id,
    String numarNIR,
    String status
) {}
