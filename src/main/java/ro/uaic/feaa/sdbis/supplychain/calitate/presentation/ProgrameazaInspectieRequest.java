package ro.uaic.feaa.sdbis.supplychain.calitate.presentation;

import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

public record ProgrameazaInspectieRequest(
    @NotNull(message = "ID-ul lotului este obligatoriu")
    UUID lotId,
    @NotNull(message = "ID-ul comenzii este obligatoriu")
    UUID comandaId,
    @NotNull(message = "ID-ul furnizorului este obligatoriu")
    UUID furnizorId,
    @NotNull(message = "Codul materialului este obligatoriu")
    String codMaterial,
    BigDecimal nivelAql,
    Integer dimensiuneEsantion,
    Integer numarAcceptare,
    LocalDate dataInceput,
    LocalDate dataSfarsit
) {}
