package ro.uaic.feaa.sdbis.supplychain.comenzi.application.query;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonRootName;
import jakarta.xml.bind.annotation.XmlAccessType;
import jakarta.xml.bind.annotation.XmlAccessorType;
import jakarta.xml.bind.annotation.XmlElement;
import jakarta.xml.bind.annotation.XmlElementWrapper;
import jakarta.xml.bind.annotation.XmlRootElement;
import ro.uaic.feaa.sdbis.supplychain.comenzi.domain.StareComanda;

import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@XmlRootElement(name = "comanda")
@XmlAccessorType(XmlAccessType.FIELD)
@JsonRootName("comanda")
public record ComandaDetaliiView(
                @XmlElement @JsonProperty("id") UUID id,
                @XmlElement @JsonProperty("numarComanda") String numarComanda,
                @XmlElement @JsonProperty("furnizorId") UUID furnizorId,
                @XmlElement @JsonProperty("furnizorDenumire") String furnizorDenumire,
                @XmlElement @JsonProperty("furnizorLocalitate") String furnizorLocalitate,
                @XmlElement @JsonProperty("cumparatorId") UUID cumparatorId,
                @XmlElement @JsonProperty("dataComanda") LocalDate dataComanda,
                @XmlElement @JsonProperty("dataLivrareCeruta") LocalDate dataLivrareCeruta,
                @XmlElement @JsonProperty("dataLivrarePromisa") LocalDate dataLivrarePromisa,
                @XmlElement @JsonProperty("depozit") String depozit,
                @XmlElement @JsonProperty("stareComanda") StareComanda stareComanda,
                @XmlElementWrapper(name = "linii") @XmlElement(name = "linie") @JsonProperty("linii") List<LinieDetaliiItemView> linii,
                @XmlElementWrapper(name = "loturi") @XmlElement(name = "lot") @JsonProperty("loturi") List<LotDetaliiItemView> loturi,
                @XmlElementWrapper(name = "expedieri") @XmlElement(name = "expediere") @JsonProperty("expedieri") List<ExpediereDetaliiItemView> expedieri)
                implements Serializable {

        public ComandaDetaliiView(UUID id, String numarComanda, UUID furnizorId, UUID cumparatorId, LocalDate dataComanda, LocalDate dataLivrareCeruta, LocalDate dataLivrarePromisa, String depozit, StareComanda stareComanda, List<LinieDetaliiItemView> linii, List<LotDetaliiItemView> loturi, List<ExpediereDetaliiItemView> expedieri) {
            this(id, numarComanda, furnizorId, null, null, cumparatorId, dataComanda, dataLivrareCeruta, dataLivrarePromisa, depozit, stareComanda, linii, loturi, expedieri);
        }

        @XmlRootElement(name = "linie")
        @XmlAccessorType(XmlAccessType.FIELD)
        public record LinieDetaliiItemView(
                        @XmlElement @JsonProperty("codMaterial") String codMaterial,
                        @XmlElement @JsonProperty("cantitate") BigDecimal cantitate,
                        @XmlElement @JsonProperty("unitateMasura") String unitateMasura,
                        @XmlElement @JsonProperty("pretUnitar") BigDecimal pretUnitar,
                        @XmlElement @JsonProperty("moneda") String moneda) implements Serializable {
        }

        @XmlRootElement(name = "lot")
        @XmlAccessorType(XmlAccessType.FIELD)
        public record LotDetaliiItemView(
                        @XmlElement @JsonProperty("idLot") UUID idLot,
                        @XmlElement @JsonProperty("codLot") String codLot,
                        @XmlElement @JsonProperty("codMaterial") String codMaterial,
                        @XmlElement @JsonProperty("cantitate") BigDecimal cantitate,
                        @XmlElement @JsonProperty("cantitatePrimita") BigDecimal cantitatePrimita,
                        @XmlElement @JsonProperty("unitateMasura") String unitateMasura,
                        @XmlElement @JsonProperty("dataProductie") LocalDate dataProductie,
                        @XmlElement @JsonProperty("dataExpirare") LocalDate dataExpirare,
                        @XmlElement @JsonProperty("stareLot") String stareLot) implements Serializable {
        }

        @XmlRootElement(name = "expediere")
        @XmlAccessorType(XmlAccessType.FIELD)
        public record ExpediereDetaliiItemView(
                        @XmlElement @JsonProperty("transportator") String transportator,
                        @XmlElement @JsonProperty("nrAwb") String nrAwb,
                        @XmlElement @JsonProperty("dataExpediere") LocalDate dataExpediere,
                        @XmlElementWrapper(name = "loturiIds") @XmlElement(name = "lotId") @JsonProperty("loturiIds") List<String> loturiIds)
                        implements Serializable {
        }
}
