package ro.uaic.feaa.sdbis.supplychain.shared;

import ro.uaic.feaa.sdbis.supplychain.shared.annotation.ValueObject;
import java.io.Serializable;
import java.math.BigDecimal;
import java.util.Objects;

/**
 * Value Object representing supplier delivery performance over a period (OTIF and price).
 * Decoupled into shared package to enable Inversion of Control between Calitate and Comenzi.
 */
@ValueObject
public record PerformantaLivrariVO(
    IdFurnizor furnizorId,
    Perioada luna,
    BigDecimal otif,
    BigDecimal conformitatePret
) implements Serializable {
    public PerformantaLivrariVO {
        Objects.requireNonNull(furnizorId, "furnizorId cannot be null");
        Objects.requireNonNull(luna, "luna cannot be null");
        Objects.requireNonNull(otif, "otif cannot be null");
        Objects.requireNonNull(conformitatePret, "conformitatePret cannot be null");
    }
}

