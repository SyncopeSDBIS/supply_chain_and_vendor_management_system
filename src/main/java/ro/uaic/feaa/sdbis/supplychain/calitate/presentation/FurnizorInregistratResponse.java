package ro.uaic.feaa.sdbis.supplychain.calitate.presentation;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonRootName;
import jakarta.xml.bind.annotation.XmlAccessType;
import jakarta.xml.bind.annotation.XmlAccessorType;
import jakarta.xml.bind.annotation.XmlElement;
import jakarta.xml.bind.annotation.XmlRootElement;

import java.io.Serializable;
import java.util.UUID;

@XmlRootElement(name = "furnizorInregistratResponse")
@XmlAccessorType(XmlAccessType.FIELD)
@JsonRootName("furnizorInregistratResponse")
public record FurnizorInregistratResponse(
        @XmlElement @JsonProperty("furnizorId") UUID furnizorId,
        @XmlElement @JsonProperty("codFiscal") String codFiscal,
        @XmlElement @JsonProperty("status") String status
) implements Serializable {}
