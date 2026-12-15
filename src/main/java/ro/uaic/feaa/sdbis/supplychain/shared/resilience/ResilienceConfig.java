package ro.uaic.feaa.sdbis.supplychain.shared.resilience;

import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.github.resilience4j.micrometer.tagged.TaggedCircuitBreakerMetrics;
import io.github.resilience4j.micrometer.tagged.TaggedRetryMetrics;
import io.github.resilience4j.retry.RetryConfig;
import io.github.resilience4j.retry.RetryRegistry;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;

/**
 * Enterprise Resilience4j configuration for external downstream integrations
 * (BNR XML FX feed, ECB/Frankfurter failover, and Stripe Payments Gateway).
 * Automatically publishes circuit-breaker state and retry counters to Micrometer/Prometheus.
 */
@Configuration
public class ResilienceConfig {

    public static final String CB_FX_BNR = "fxBnr";
    public static final String CB_FX_FRANKFURTER = "fxFrankfurter";
    public static final String CB_STRIPE_GATEWAY = "stripeGateway";

    public static final String RETRY_FX_PROVIDER = "fxProvider";
    public static final String RETRY_STRIPE_GATEWAY = "stripeGateway";

    @Bean
    public CircuitBreakerRegistry circuitBreakerRegistry(ObjectProvider<MeterRegistry> meterRegistryProvider) {
        CircuitBreakerConfig fxConfig = CircuitBreakerConfig.custom()
                .slidingWindowSize(6)
                .minimumNumberOfCalls(3)
                .failureRateThreshold(50f)
                .waitDurationInOpenState(Duration.ofMinutes(3))
                .permittedNumberOfCallsInHalfOpenState(2)
                .automaticTransitionFromOpenToHalfOpenEnabled(true)
                .build();

        CircuitBreakerConfig stripeConfig = CircuitBreakerConfig.custom()
                .slidingWindowSize(10)
                .minimumNumberOfCalls(5)
                .failureRateThreshold(50f)
                .waitDurationInOpenState(Duration.ofSeconds(30))
                .permittedNumberOfCallsInHalfOpenState(3)
                .automaticTransitionFromOpenToHalfOpenEnabled(true)
                .ignoreExceptions(IllegalArgumentException.class, IllegalStateException.class)
                .build();

        CircuitBreakerRegistry registry = CircuitBreakerRegistry.ofDefaults();
        registry.circuitBreaker(CB_FX_BNR, fxConfig);
        registry.circuitBreaker(CB_FX_FRANKFURTER, fxConfig);
        registry.circuitBreaker(CB_STRIPE_GATEWAY, stripeConfig);

        MeterRegistry meterRegistry = meterRegistryProvider.getIfAvailable();
        if (meterRegistry != null) {
            TaggedCircuitBreakerMetrics.ofCircuitBreakerRegistry(registry).bindTo(meterRegistry);
        }
        return registry;
    }

    @Bean
    public RetryRegistry retryRegistry(ObjectProvider<MeterRegistry> meterRegistryProvider) {
        RetryConfig fxRetry = RetryConfig.custom()
                .maxAttempts(2)
                .waitDuration(Duration.ofMillis(400))
                .build();

        RetryConfig stripeRetry = RetryConfig.custom()
                .maxAttempts(2)
                .waitDuration(Duration.ofMillis(500))
                .ignoreExceptions(IllegalArgumentException.class, IllegalStateException.class)
                .build();

        RetryRegistry registry = RetryRegistry.ofDefaults();
        registry.retry(RETRY_FX_PROVIDER, fxRetry);
        registry.retry(RETRY_STRIPE_GATEWAY, stripeRetry);

        MeterRegistry meterRegistry = meterRegistryProvider.getIfAvailable();
        if (meterRegistry != null) {
            TaggedRetryMetrics.ofRetryRegistry(registry).bindTo(meterRegistry);
        }
        return registry;
    }
}
