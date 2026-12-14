package ro.uaic.feaa.sdbis.supplychain.comenzi.application.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonRootName;
import jakarta.xml.bind.annotation.XmlAccessType;
import jakarta.xml.bind.annotation.XmlAccessorType;
import jakarta.xml.bind.annotation.XmlElement;
import jakarta.xml.bind.annotation.XmlRootElement;

import java.io.Serializable;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Structured request payload for updating order attributes (PUT /api/comenzi/{id}).
 */
@XmlRootElement(name = "actualizareComandaRequest")
@XmlAccessorType(XmlAccessType.FIELD)
@JsonRootName("actualizareComandaRequest")
public record ActualizareComandaRequest(
    @XmlElement @JsonProperty("id") UUID id,
    @XmlElement @JsonProperty("dataLivrareCeruta") LocalDate dataLivrareCeruta,
    @XmlElement @JsonProperty("depozit") String depozit
) implements Serializable {
    public ActualizareComandaRequest(LocalDate dataLivrareCeruta, String depozit) {
        this(null, dataLivrareCeruta, depozit);
    }
}
