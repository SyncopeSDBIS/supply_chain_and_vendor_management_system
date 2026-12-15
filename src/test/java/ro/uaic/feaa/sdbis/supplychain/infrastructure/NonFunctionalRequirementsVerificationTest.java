package ro.uaic.feaa.sdbis.supplychain.infrastructure;

import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MockMvc;
import ro.uaic.feaa.sdbis.supplychain.infrastructure.configuration.RequestCorrelationFilter;
import ro.uaic.feaa.sdbis.supplychain.securitate.JwtTokenService;
import ro.uaic.feaa.sdbis.supplychain.shared.resilience.ResilienceConfig;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@DisplayName("Non-Functional Requirements Verification (Correlation ID, Prometheus, Circuit Breaker)")
class NonFunctionalRequirementsVerificationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private CircuitBreakerRegistry circuitBreakerRegistry;

    @Autowired
    private JwtTokenService jwtTokenService;

    private String adminBearerToken() {
        return "Bearer " + jwtTokenService.generateToken(UUID.randomUUID().toString(), "admin", "ROLE_ADMIN");
    }

    @Test
    @DisplayName("X-Request-Id is automatically generated on responses, echoed when valid, and sanitized when unsafe")
    void correlationIdIsGeneratedAndPropagated() throws Exception {
        String bearer = adminBearerToken();

        // 1. Auto-generated UUID when client does not send X-Request-Id
        mockMvc.perform(get("/api/v1/fx/rates")
                        .header(HttpHeaders.AUTHORIZATION, bearer))
                .andExpect(status().isOk())
                .andExpect(header().string(
                        RequestCorrelationFilter.REQUEST_ID_HEADER,
                        matchesPattern("^[0-9a-fA-F-]{36}$")));

        // 2. Preserved when client sends a valid X-Request-Id
        mockMvc.perform(get("/api/v1/fx/rates")
                        .header(HttpHeaders.AUTHORIZATION, bearer)
                        .header(RequestCorrelationFilter.REQUEST_ID_HEADER, "trident-req-2026-01"))
                .andExpect(status().isOk())
                .andExpect(header().string(RequestCorrelationFilter.REQUEST_ID_HEADER, "trident-req-2026-01"));

        // 3. Sanitized / replaced when client sends unsafe CRLF or illegal characters
        mockMvc.perform(get("/api/v1/fx/rates")
                        .header(HttpHeaders.AUTHORIZATION, bearer)
                        .header(RequestCorrelationFilter.REQUEST_ID_HEADER, "bad id\r\nInjected: true"))
                .andExpect(status().isOk())
                .andExpect(header().string(
                        RequestCorrelationFilter.REQUEST_ID_HEADER,
                        not(containsString("Injected"))));
    }

    @Test
    @DisplayName("RFC 7807 ProblemDetail error responses include requestId for log correlation")
    void errorResponseIncludesRequestId() throws Exception {
        mockMvc.perform(get("/api/v1/fx/convert")
                        .header(HttpHeaders.AUTHORIZATION, adminBearerToken())
                        .param("amount", "100")
                        .param("from", "INVALID_CODE")
                        .param("to", "RON")
                        .header(RequestCorrelationFilter.REQUEST_ID_HEADER, "err-trace-99"))
                .andExpect(status().isBadRequest())
                .andExpect(header().string(RequestCorrelationFilter.REQUEST_ID_HEADER, "err-trace-99"))
                .andExpect(jsonPath("$.requestId").value("err-trace-99"));
    }

    @Test
    @DisplayName("Actuator exposes Prometheus metrics including Resilience4j circuit breakers")
    void prometheusEndpointExposesMetrics() throws Exception {
        mockMvc.perform(get("/actuator/prometheus")
                        .header(HttpHeaders.AUTHORIZATION, adminBearerToken()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("resilience4j_circuitbreaker_state")));
    }

    @Test
    @DisplayName("Resilience4j FX CircuitBreaker opens after consecutive failures and fast-fails subsequent calls")
    void circuitBreakerOpensAndFastFails() {
        CircuitBreaker cb = circuitBreakerRegistry.circuitBreaker(ResilienceConfig.CB_FX_BNR);
        cb.reset();
        AtomicInteger invocations = new AtomicInteger(0);

        try {
            for (int i = 0; i < 3; i++) {
                assertThrows(RuntimeException.class, () -> cb.executeSupplier(() -> {
                    invocations.incrementAndGet();
                    throw new RuntimeException("Simulated BNR network timeout");
                }));
            }

            assertEquals(CircuitBreaker.State.OPEN, cb.getState());
            assertEquals(3, invocations.get());

            assertThrows(CallNotPermittedException.class, () -> cb.executeSupplier(() -> {
                invocations.incrementAndGet();
                return "should-not-run";
            }));
            assertEquals(3, invocations.get(), "Open circuit breaker must NOT invoke downstream supplier");
        } finally {
            cb.reset();
        }
    }
}
