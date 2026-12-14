package ro.uaic.feaa.sdbis.supplychain.facturi.application.query;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonRootName;
import jakarta.xml.bind.annotation.XmlAccessType;
import jakarta.xml.bind.annotation.XmlAccessorType;
import jakarta.xml.bind.annotation.XmlElement;
import jakarta.xml.bind.annotation.XmlElementWrapper;
import jakarta.xml.bind.annotation.XmlRootElement;
import ro.uaic.feaa.sdbis.supplychain.facturi.domain.StareFactura;
import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@XmlRootElement(name = "factura")
@XmlAccessorType(XmlAccessType.FIELD)
@JsonRootName("factura")
public record FacturaDetaliiView(
        @XmlElement @JsonProperty("id") UUID id,
        @XmlElement @JsonProperty("serie") String serie,
        @XmlElement @JsonProperty("numar") String numar,
        @XmlElement @JsonProperty("furnizorId") UUID furnizorId,
        @XmlElement @JsonProperty("comandaId") UUID comandaId,
        @XmlElement @JsonProperty("dataEmitere") LocalDate dataEmitere,
        @XmlElement @JsonProperty("dataScadenta") LocalDate dataScadenta,
        @XmlElement @JsonProperty("valoareFaraTva") BigDecimal valoareFaraTva,
        @XmlElement @JsonProperty("valoareTva") BigDecimal valoareTva,
        @XmlElement @JsonProperty("valoareTotala") BigDecimal valoareTotala,
        @XmlElement @JsonProperty("sumaPlatita") BigDecimal sumaPlatita,
        @XmlElement @JsonProperty("restDePlata") BigDecimal restDePlata,
        @XmlElement @JsonProperty("moneda") String moneda,
        @XmlElement @JsonProperty("stareFactura") StareFactura stareFactura,
        @XmlElement @JsonProperty("furnizorBlocat") boolean furnizorBlocat,
        @XmlElementWrapper(name = "linii") @XmlElement(name = "linie") @JsonProperty("linii") List<LinieFacturaDetaliiItemView> linii
) implements Serializable {

    @XmlRootElement(name = "linie")
    @XmlAccessorType(XmlAccessType.FIELD)
    public record LinieFacturaDetaliiItemView(
            @XmlElement @JsonProperty("codMaterial") String codMaterial,
            @XmlElement @JsonProperty("cantitate") BigDecimal cantitate,
            @XmlElement @JsonProperty("unitateMasura") String unitateMasura,
            @XmlElement @JsonProperty("pretUnitar") BigDecimal pretUnitar,
            @XmlElement @JsonProperty("moneda") String moneda,
            @XmlElement @JsonProperty("cotaTva") BigDecimal cotaTva
    ) implements Serializable {}
}
