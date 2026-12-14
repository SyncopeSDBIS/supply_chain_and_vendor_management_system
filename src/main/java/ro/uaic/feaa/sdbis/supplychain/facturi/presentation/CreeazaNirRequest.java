package ro.uaic.feaa.sdbis.supplychain.facturi.presentation;

import com.fasterxml.jackson.annotation.JsonAlias;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record CreeazaNirRequest(
    @JsonAlias({"numar", "numarNIR"})
    String numarNIR,
    @NotNull(message = "ID-ul comenzii este obligatoriu")
    UUID comandaId,
    UUID eventSursaId,
    @JsonAlias({"dataReceptie", "dataReception"})
    LocalDate dataReception,
    @NotEmpty(message = "Lista de linii NIR nu poate fi vida")
    @Valid
    List<LinieNirItemRequest> linii
) {
    public record LinieNirItemRequest(
        UUID lotId,
        @NotBlank(message = "Codul materialului este obligatoriu")
        String materialCod,
        @NotNull(message = "Cantitatea receptionata este obligatorie")
        @Positive(message = "Cantitatea receptionata trebuie sa fie strict pozitiva")
        BigDecimal cantitateReceptionata,
        @NotBlank(message = "Unitatea de masura este obligatorie")
        String unitateMasura
    ) {}
}
