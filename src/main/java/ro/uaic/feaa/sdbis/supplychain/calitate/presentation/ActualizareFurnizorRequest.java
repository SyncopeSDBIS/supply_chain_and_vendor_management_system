package ro.uaic.feaa.sdbis.supplychain.calitate.presentation;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonRootName;
import jakarta.xml.bind.annotation.XmlAccessType;
import jakarta.xml.bind.annotation.XmlAccessorType;
import jakarta.xml.bind.annotation.XmlElement;
import jakarta.xml.bind.annotation.XmlRootElement;

import java.io.Serializable;
import java.util.Set;

@XmlRootElement(name = "actualizareFurnizorRequest")
@XmlAccessorType(XmlAccessType.FIELD)
@JsonRootName("actualizareFurnizorRequest")
public record ActualizareFurnizorRequest(
    @XmlElement @JsonProperty("denumire") String denumire,
    @XmlElement @JsonProperty("strada") String strada,
    @XmlElement @JsonProperty("numar") String numar,
    @XmlElement @JsonProperty("localitate") String localitate,
    @XmlElement @JsonProperty("codPostal") String codPostal,
    @XmlElement @JsonProperty("emailuri") Set<String> emailuri,
    @XmlElement @JsonProperty("iban") String iban,
    @XmlElement @JsonProperty("termenPlataZile") Integer termenPlataZile,
    @XmlElement @JsonProperty("moneda") String moneda,
    @XmlElement @JsonProperty("categorii") Set<String> categorii
) implements Serializable {}
