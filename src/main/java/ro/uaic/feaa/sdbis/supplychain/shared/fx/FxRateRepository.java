package ro.uaic.feaa.sdbis.supplychain.shared.fx;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

@Repository
public interface FxRateRepository extends JpaRepository<FxRateEntity, Long> {

    Optional<FxRateEntity> findByRateDateAndCurrencyCode(LocalDate rateDate, String currencyCode);

    Optional<FxRateEntity> findFirstByCurrencyCodeAndRateDateLessThanEqualOrderByRateDateDesc(
            String currencyCode, LocalDate rateDate);

    List<FxRateEntity> findByRateDate(LocalDate rateDate);

    @Query("SELECT MAX(f.rateDate) FROM FxRateEntity f")
    Optional<LocalDate> findLatestRateDate();
}
