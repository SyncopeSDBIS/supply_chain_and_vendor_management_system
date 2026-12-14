package ro.uaic.feaa.sdbis.supplychain.facturi.presentation;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonRootName;
import jakarta.xml.bind.annotation.XmlAccessType;
import jakarta.xml.bind.annotation.XmlAccessorType;
import jakarta.xml.bind.annotation.XmlElement;
import jakarta.xml.bind.annotation.XmlRootElement;

import java.io.Serializable;
import java.util.UUID;

@XmlRootElement(name = "facturaInregistrataResponse")
@XmlAccessorType(XmlAccessType.FIELD)
@JsonRootName("facturaInregistrataResponse")
public record FacturaInregistrataResponse(
        @XmlElement @JsonProperty("facturaId") UUID facturaId,
        @XmlElement @JsonProperty("status") String status
) implements Serializable {}
