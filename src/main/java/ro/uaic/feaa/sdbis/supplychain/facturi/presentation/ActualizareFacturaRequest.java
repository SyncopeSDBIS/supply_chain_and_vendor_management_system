package ro.uaic.feaa.sdbis.supplychain.facturi.presentation;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonRootName;
import jakarta.xml.bind.annotation.XmlAccessType;
import jakarta.xml.bind.annotation.XmlAccessorType;
import jakarta.xml.bind.annotation.XmlElement;
import jakarta.xml.bind.annotation.XmlRootElement;

import java.io.Serializable;
import java.time.LocalDate;

@XmlRootElement(name = "actualizareFacturaRequest")
@XmlAccessorType(XmlAccessType.FIELD)
@JsonRootName("actualizareFacturaRequest")
public record ActualizareFacturaRequest(
    @XmlElement @JsonProperty("dataScadenta") LocalDate dataScadenta,
    @XmlElement @JsonProperty("observatii") String observatii
) implements Serializable {
    public ActualizareFacturaRequest() {
        this(null, null);
    }
}
