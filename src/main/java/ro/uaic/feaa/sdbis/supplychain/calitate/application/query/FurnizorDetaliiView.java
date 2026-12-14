package ro.uaic.feaa.sdbis.supplychain.calitate.application.query;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonRootName;
import jakarta.xml.bind.annotation.XmlAccessType;
import jakarta.xml.bind.annotation.XmlAccessorType;
import jakarta.xml.bind.annotation.XmlElement;
import jakarta.xml.bind.annotation.XmlElementWrapper;
import jakarta.xml.bind.annotation.XmlRootElement;
import ro.uaic.feaa.sdbis.supplychain.calitate.domain.Calificativ;
import ro.uaic.feaa.sdbis.supplychain.calitate.domain.StareFurnizor;
import java.io.Serializable;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@XmlRootElement(name = "furnizor")
@XmlAccessorType(XmlAccessType.FIELD)
@JsonRootName("furnizor")
public record FurnizorDetaliiView(
        @XmlElement @JsonProperty("id") UUID id,
        @XmlElement @JsonProperty("codFiscal") String codFiscal,
        @XmlElement @JsonProperty("denumire") String denumire,
        @XmlElement @JsonProperty("strada") String strada,
        @XmlElement @JsonProperty("numar") String numar,
        @XmlElement @JsonProperty("localitate") String localitate,
        @XmlElement @JsonProperty("codPostal") String codPostal,
        @XmlElementWrapper(name = "emailuri") @XmlElement(name = "email") @JsonProperty("emailuri") Set<String> emailuri,
        @XmlElement @JsonProperty("iban") String iban,
        @XmlElement @JsonProperty("termenPlataZile") Integer termenPlataZile,
        @XmlElement @JsonProperty("moneda") String moneda,
        @XmlElement @JsonProperty("stare") StareFurnizor stare,
        @XmlElement @JsonProperty("inspectiiNeconformeConsecutive") int inspectiiNeconformeConsecutive,
        @XmlElement @JsonProperty("calificativCurent") Calificativ calificativCurent,
        @XmlElement @JsonProperty("scorCurent") BigDecimal scorCurent,
        @XmlElementWrapper(name = "categorii") @XmlElement(name = "categorie") @JsonProperty("categorii") Set<String> categorii,
        @JsonProperty("preturiNegociate") Map<String, BigDecimal> preturiNegociate,
        @XmlElementWrapper(name = "istoricScorecarduri") @XmlElement(name = "scorecard") @JsonProperty("istoricScorecarduri") List<IstoricCalificativItemView> istoricScorecarduri
) implements Serializable {}
