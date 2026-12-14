package ro.uaic.feaa.sdbis.supplychain.infrastructure.presentation.v1;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import ro.uaic.feaa.sdbis.supplychain.shared.fx.ExchangeRateService;

import java.math.BigDecimal;
import java.time.LocalDate;

@RestController
@RequestMapping("/api/v1/fx")
@Tag(name = "Foreign Exchange v1", description = "Enterprise live BNR/ECB FX rates, conversion, and refresh endpoints")
public class FxRatesV1Ctrl {

    private final ExchangeRateService exchangeRateService;

    public FxRatesV1Ctrl(ExchangeRateService exchangeRateService) {
        this.exchangeRateService = exchangeRateService;
    }

    @GetMapping("/rates")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Returns live BNR/ECB reference FX rates relative to the requested reporting currency")
    public ResponseEntity<ExchangeRateService.FxSnapshot> getRates(
            @RequestParam(name = "base", defaultValue = "RON") String base) {
        return ResponseEntity.ok(exchangeRateService.getSnapshot(base));
    }

    @PostMapping("/refresh")
    @PreAuthorize("hasAnyRole('ADMIN', 'FINANCE')")
    @Operation(summary = "Forces an immediate live refresh from BNR XML / ECB Frankfurter and persists rates to DB")
    public ResponseEntity<ExchangeRateService.FxSnapshot> refreshRates(
            @RequestParam(name = "base", defaultValue = "RON") String base) {
        return ResponseEntity.ok(exchangeRateService.forceRefresh(base));
    }

    @GetMapping("/convert")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Converts an amount between two ISO-4217 currencies using live or historical BNR/ECB rates")
    public ResponseEntity<ExchangeRateService.FxConversionResult> convert(
            @RequestParam(name = "amount") BigDecimal amount,
            @RequestParam(name = "from") String from,
            @RequestParam(name = "to") String to,
            @RequestParam(name = "date", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return ResponseEntity.ok(exchangeRateService.convertDetailed(amount, from, to, date));
    }
}
