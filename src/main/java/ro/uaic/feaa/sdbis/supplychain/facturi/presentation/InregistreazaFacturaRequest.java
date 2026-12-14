package ro.uaic.feaa.sdbis.supplychain.facturi.presentation;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.io.Serializable;
import java.math.BigDecimal;
import java.util.UUID;

/**
 * Request DTO for supplier invoice registration with BigDecimal precision and Bean Validation.
 */
public class InregistreazaFacturaRequest implements Serializable {
    private static final long serialVersionUID = 1L;

    @NotBlank(message = "Seria facturii este obligatorie")
    @Size(min = 1, max = 20, message = "Seria facturii trebuie sa contina intre 1 si 20 caractere")
    private String serie;

    @NotBlank(message = "Numarul facturii este obligatoriu")
    @Size(min = 1, max = 50, message = "Numarul facturii trebuie sa contina intre 1 si 50 caractere")
    private String numar;

    @NotBlank(message = "Data emiterii este obligatorie")
    private String dataEmitere;

    @NotBlank(message = "Data scadentei este obligatorie")
    private String dataScadenta;

    @NotNull(message = "Identificatorul comenzii este obligatoriu")
    private UUID comandaId;

    @NotNull(message = "Identificatorul furnizorului este obligatoriu")
    private UUID furnizorId;

    @NotBlank(message = "Moneda este obligatorie")
    @Pattern(regexp = "EUR|RON|USD", message = "Moneda trebuie sa fie una dintre: EUR, RON, USD")
    private String moneda = "EUR";

    @NotBlank(message = "Codul materialului este obligatoriu")
    private String materialCod;

    @NotNull(message = "Cantitatea facturata este obligatorie")
    @Positive(message = "Cantitatea facturata trebuie sa fie strict pozitiva")
    private BigDecimal cantitate;

    @NotBlank(message = "Unitatea de masura este obligatorie")
    private String unitate;

    @NotNull(message = "Pretul unitar este obligatoriu")
    @PositiveOrZero(message = "Pretul unitar trebuie sa fie pozitiv sau zero")
    private BigDecimal pretUnitar;

    @PositiveOrZero(message = "Cota TVA trebuie sa fie pozitiva sau zero")
    private BigDecimal cotaTva = new BigDecimal("0.19");

    public InregistreazaFacturaRequest() {}

    public InregistreazaFacturaRequest(String serie, String numar, String dataEmitere, String dataScadenta,
                                       UUID comandaId, UUID furnizorId, String moneda, String materialCod,
                                       BigDecimal cantitate, String unitate, BigDecimal pretUnitar) {
        this.serie = serie;
        this.numar = numar;
        this.dataEmitere = dataEmitere;
        this.dataScadenta = dataScadenta;
        this.comandaId = comandaId;
        this.furnizorId = furnizorId;
        this.moneda = moneda != null ? moneda : "EUR";
        this.materialCod = materialCod;
        this.cantitate = cantitate;
        this.unitate = unitate;
        this.pretUnitar = pretUnitar;
    }

    public String getSerie() { return serie; }
    public void setSerie(String serie) { this.serie = serie; }

    public String getNumar() { return numar; }
    public void setNumar(String numar) { this.numar = numar; }

    public String getDataEmitere() { return dataEmitere; }
    public void setDataEmitere(String dataEmitere) { this.dataEmitere = dataEmitere; }

    public String getDataScadenta() { return dataScadenta; }
    public void setDataScadenta(String dataScadenta) { this.dataScadenta = dataScadenta; }

    public UUID getComandaId() { return comandaId; }
    public void setComandaId(UUID comandaId) { this.comandaId = comandaId; }

    public UUID getFurnizorId() { return furnizorId; }
    public void setFurnizorId(UUID furnizorId) { this.furnizorId = furnizorId; }

    public String getMoneda() { return moneda; }
    public void setMoneda(String moneda) { this.moneda = moneda; }

    public String getMaterialCod() { return materialCod; }
    public void setMaterialCod(String materialCod) { this.materialCod = materialCod; }

    public BigDecimal getCantitate() { return cantitate; }
    public void setCantitate(BigDecimal cantitate) { this.cantitate = cantitate; }

    public String getUnitate() { return unitate; }
    public void setUnitate(String unitate) { this.unitate = unitate; }

    public BigDecimal getPretUnitar() { return pretUnitar; }
    public void setPretUnitar(BigDecimal pretUnitar) { this.pretUnitar = pretUnitar; }

    public BigDecimal getCotaTva() { return cotaTva; }
    public void setCotaTva(BigDecimal cotaTva) { this.cotaTva = cotaTva; }
}
