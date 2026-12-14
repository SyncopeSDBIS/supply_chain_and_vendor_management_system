package ro.uaic.feaa.sdbis.supplychain.comenzi.application.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import jakarta.xml.bind.annotation.XmlAccessType;
import jakarta.xml.bind.annotation.XmlAccessorType;
import jakarta.xml.bind.annotation.XmlElement;
import jakarta.xml.bind.annotation.XmlElementWrapper;
import jakarta.xml.bind.annotation.XmlRootElement;
import java.io.Serializable;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@XmlRootElement(name = "creeazaComandaRequest")
@XmlAccessorType(XmlAccessType.FIELD)
public class CreeazaComandaRequest implements Serializable {
    private static final long serialVersionUID = 1L;


    @NotBlank(message = "Numarul de comanda este obligatoriu")
    @Size(min = 3, max = 100, message = "Numarul de comanda trebuie sa aiba intre 3 si 100 caractere")
    @XmlElement
    @JsonProperty("numarComanda")
    private String numarComanda;

    @NotNull(message = "Furnizor ID este obligatoriu")
    @XmlElement
    @JsonProperty("furnizorId")
    private UUID furnizorId;

    @NotNull(message = "Cumparator ID este obligatoriu")
    @XmlElement
    @JsonProperty("cumparatorId")
    private UUID cumparatorId;

    @XmlElement
    @JsonProperty("dataComanda")
    private LocalDate dataComanda;

    @NotNull(message = "Data livrare ceruta este obligatorie")
    @XmlElement
    @JsonProperty("dataLivrareCeruta")
    private LocalDate dataLivrareCeruta;

    @NotBlank(message = "Depozitul este obligatoriu")
    @Size(max = 255, message = "Depozitul nu poate depasi 255 caractere")
    @XmlElement
    @JsonProperty("depozit")
    private String depozit;

    @NotEmpty(message = "Comanda trebuie sa contina cel putin o linie")
    @Valid
    @XmlElementWrapper(name = "linii")
    @XmlElement(name = "linie")
    @JsonProperty("linii")
    @SuppressWarnings("serial") // Collection interface List does not implement Serializable directly; runtime instance is ArrayList
    private List<LinieComandaRequestDTO> linii = new ArrayList<>();

    public CreeazaComandaRequest() {}

    public CreeazaComandaRequest(String numarComanda, UUID furnizorId, UUID cumparatorId, LocalDate dataComanda, LocalDate dataLivrareCeruta, String depozit, List<LinieComandaRequestDTO> linii) {
        this.numarComanda = numarComanda;
        this.furnizorId = furnizorId;
        this.cumparatorId = cumparatorId;
        this.dataComanda = dataComanda;
        this.dataLivrareCeruta = dataLivrareCeruta;
        this.depozit = depozit;
        if (linii != null) {
            this.linii = linii;
        }
    }

    public String getNumarComanda() { return numarComanda; }
    public void setNumarComanda(String numarComanda) { this.numarComanda = numarComanda; }

    public UUID getFurnizorId() { return furnizorId; }
    public void setFurnizorId(UUID furnizorId) { this.furnizorId = furnizorId; }

    public UUID getCumparatorId() { return cumparatorId; }
    public void setCumparatorId(UUID cumparatorId) { this.cumparatorId = cumparatorId; }

    public LocalDate getDataComanda() { return dataComanda; }
    public void setDataComanda(LocalDate dataComanda) { this.dataComanda = dataComanda; }

    public LocalDate getDataLivrareCeruta() { return dataLivrareCeruta; }
    public void setDataLivrareCeruta(LocalDate dataLivrareCeruta) { this.dataLivrareCeruta = dataLivrareCeruta; }

    public String getDepozit() { return depozit; }
    public void setDepozit(String depozit) { this.depozit = depozit; }

    public List<LinieComandaRequestDTO> getLinii() { return linii; }
    public void setLinii(List<LinieComandaRequestDTO> linii) { this.linii = linii; }
}
