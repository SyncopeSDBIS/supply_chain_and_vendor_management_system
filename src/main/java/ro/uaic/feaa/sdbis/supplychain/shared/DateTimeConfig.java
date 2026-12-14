package ro.uaic.feaa.sdbis.supplychain.shared;

import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

/**
 * Spring configuration for injecting Clock instance
 * across all time-dependent services and components.
 */
@Configuration
public class DateTimeConfig {

    @Bean
    @ConditionalOnMissingBean
    public Clock clock() {
        return TimeProvider.getClock();
    }
}

