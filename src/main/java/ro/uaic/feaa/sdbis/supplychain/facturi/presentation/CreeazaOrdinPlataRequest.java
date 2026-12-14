package ro.uaic.feaa.sdbis.supplychain.facturi.presentation;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import java.io.Serializable;
import java.math.BigDecimal;
import java.util.UUID;

/**
 * Request DTO for payment order creation (BigDecimal monetary precision).
 */
public class CreeazaOrdinPlataRequest implements Serializable {
    private static final long serialVersionUID = 1L;

    @NotNull(message = "Suma ordinului de plata este obligatorie")
    @Positive(message = "Suma ordinului de plata trebuie sa fie strict pozitiva")
    private BigDecimal suma;

    @NotBlank(message = "Moneda este obligatorie")
    @Pattern(regexp = "EUR|RON|USD", message = "Moneda trebuie sa fie una dintre: EUR, RON, USD")
    private String moneda = "EUR";

    @NotNull(message = "Identificatorul utilizatorului creator este obligatoriu")
    private UUID creatDe;

    public CreeazaOrdinPlataRequest() {}

    public CreeazaOrdinPlataRequest(BigDecimal suma, String moneda, UUID creatDe) {
        this.suma = suma;
        this.moneda = moneda != null ? moneda : "EUR";
        this.creatDe = creatDe;
    }

    public BigDecimal getSuma() { return suma; }
    public void setSuma(BigDecimal suma) { this.suma = suma; }

    public String getMoneda() { return moneda; }
    public void setMoneda(String moneda) { this.moneda = moneda; }

    public UUID getCreatDe() { return creatDe; }
    public void setCreatDe(UUID creatDe) { this.creatDe = creatDe; }
}
