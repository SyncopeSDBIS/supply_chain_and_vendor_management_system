package ro.uaic.feaa.sdbis.supplychain.infrastructure.presentation.v1;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import ro.uaic.feaa.sdbis.supplychain.shared.fx.ExchangeRateService;

@RestController
@RequestMapping("/api/v1/fx")
@Tag(name = "Foreign Exchange v1", description = "Enterprise reference FX rates for multi-currency reporting")
public class FxRatesV1Ctrl {

    private final ExchangeRateService exchangeRateService;

    public FxRatesV1Ctrl(ExchangeRateService exchangeRateService) {
        this.exchangeRateService = exchangeRateService;
    }

    @GetMapping("/rates")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Returneaza cursurile valutare de referinta relative la moneda de raportare")
    public ResponseEntity<ExchangeRateService.FxSnapshot> getRates(
            @RequestParam(name = "base", defaultValue = "RON") String base) {
        return ResponseEntity.ok(exchangeRateService.getSnapshot(base));
    }
}
