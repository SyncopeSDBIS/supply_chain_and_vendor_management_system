package ro.uaic.feaa.sdbis.supplychain.comenzi.presentation;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonRootName;
import jakarta.xml.bind.annotation.XmlAccessType;
import jakarta.xml.bind.annotation.XmlAccessorType;
import jakarta.xml.bind.annotation.XmlElement;
import jakarta.xml.bind.annotation.XmlRootElement;

import java.io.Serializable;
import java.util.UUID;

@XmlRootElement(name = "lotPlanificatResponse")
@XmlAccessorType(XmlAccessType.FIELD)
@JsonRootName("lotPlanificatResponse")
public record LotPlanificatResponse(
        @XmlElement @JsonProperty("lotId") UUID lotId,
        @XmlElement @JsonProperty("codLot") String codLot
) implements Serializable {}
