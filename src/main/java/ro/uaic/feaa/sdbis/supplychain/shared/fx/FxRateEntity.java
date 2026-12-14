package ro.uaic.feaa.sdbis.supplychain.shared.fx;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

/**
 * Persistent daily FX reference rate anchored to RON (1 unit of currencyCode = rateToRon RON).
 */
@Entity
@Table(
        name = "fx_rates",
        uniqueConstraints = @UniqueConstraint(name = "uk_fx_rates_date_currency", columnNames = {"rate_date", "currency_code"})
)
public class FxRateEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "rate_date", nullable = false)
    private LocalDate rateDate;

    @Column(name = "currency_code", nullable = false, length = 3)
    private String currencyCode;

    @Column(name = "rate_to_ron", nullable = false, precision = 18, scale = 6)
    private BigDecimal rateToRon;

    @Column(name = "multiplier", nullable = false)
    private int multiplier = 1;

    @Column(name = "source", nullable = false, length = 80)
    private String source;

    @Column(name = "fetched_at", nullable = false)
    private Instant fetchedAt;

    protected FxRateEntity() {}

    public FxRateEntity(LocalDate rateDate, String currencyCode, BigDecimal rateToRon, int multiplier, String source, Instant fetchedAt) {
        this.rateDate = rateDate;
        this.currencyCode = currencyCode;
        this.rateToRon = rateToRon;
        this.multiplier = multiplier;
        this.source = source;
        this.fetchedAt = fetchedAt;
    }

    public Long getId() { return id; }
    public LocalDate getRateDate() { return rateDate; }
    public String getCurrencyCode() { return currencyCode; }
    public BigDecimal getRateToRon() { return rateToRon; }
    public int getMultiplier() { return multiplier; }
    public String getSource() { return source; }
    public Instant getFetchedAt() { return fetchedAt; }

    public void updateRate(BigDecimal rateToRon, int multiplier, String source, Instant fetchedAt) {
        this.rateToRon = rateToRon;
        this.multiplier = multiplier;
        this.source = source;
        this.fetchedAt = fetchedAt;
    }
}
