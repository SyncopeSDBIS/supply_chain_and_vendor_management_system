package ro.uaic.feaa.sdbis.supplychain.comenzi.presentation;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonRootName;
import jakarta.xml.bind.annotation.XmlAccessType;
import jakarta.xml.bind.annotation.XmlAccessorType;
import jakarta.xml.bind.annotation.XmlElement;
import jakarta.xml.bind.annotation.XmlRootElement;

import java.io.Serializable;
import java.util.UUID;

@XmlRootElement(name = "comandaCreatedResponse")
@XmlAccessorType(XmlAccessType.FIELD)
@JsonRootName("comandaCreatedResponse")
public record ComandaCreatedResponse(
        @XmlElement @JsonProperty("comandaId") UUID comandaId,
        @XmlElement @JsonProperty("numarComanda") String numarComanda,
        @XmlElement @JsonProperty("status") String status
) implements Serializable {}
