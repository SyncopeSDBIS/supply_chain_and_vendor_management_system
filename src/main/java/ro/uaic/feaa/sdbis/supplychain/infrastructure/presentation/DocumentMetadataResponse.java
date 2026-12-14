package ro.uaic.feaa.sdbis.supplychain.infrastructure.presentation;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonRootName;
import jakarta.xml.bind.annotation.XmlAccessType;
import jakarta.xml.bind.annotation.XmlAccessorType;
import jakarta.xml.bind.annotation.XmlElement;
import jakarta.xml.bind.annotation.XmlRootElement;

import java.io.Serializable;
import java.time.Instant;
import java.util.UUID;

@XmlRootElement(name = "documentMetadataResponse")
@XmlAccessorType(XmlAccessType.FIELD)
@JsonRootName("documentMetadataResponse")
public record DocumentMetadataResponse(
        @XmlElement @JsonProperty("id") UUID id,
        @XmlElement @JsonProperty("tipDocument") String tipDocument,
        @XmlElement @JsonProperty("referintaId") UUID referintaId,
        @XmlElement @JsonProperty("numeFisier") String numeFisier,
        @XmlElement @JsonProperty("tipContinut") String tipContinut,
        @XmlElement @JsonProperty("dimensiuneBytes") long dimensiuneBytes,
        @XmlElement @JsonProperty("dataIncarcare") Instant dataIncarcare
) implements Serializable {}
