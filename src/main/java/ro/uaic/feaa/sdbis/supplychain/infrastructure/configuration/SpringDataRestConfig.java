package ro.uaic.feaa.sdbis.supplychain.infrastructure.configuration;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.rest.core.config.RepositoryRestConfiguration;
import org.springframework.data.rest.core.mapping.ExposureConfiguration;
import org.springframework.data.rest.webmvc.config.RepositoryRestConfigurer;
import org.springframework.data.rest.webmvc.spi.BackendIdConverter;
import org.springframework.http.HttpMethod;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import ro.uaic.feaa.sdbis.supplychain.calitate.domain.Furnizor;
import ro.uaic.feaa.sdbis.supplychain.calitate.domain.InspectieCalitate;
import ro.uaic.feaa.sdbis.supplychain.calitate.domain.RaportNeconformitate;
import ro.uaic.feaa.sdbis.supplychain.comenzi.domain.ComandaAprovizionare;
import ro.uaic.feaa.sdbis.supplychain.facturi.domain.FacturaFurnizor;
import ro.uaic.feaa.sdbis.supplychain.facturi.domain.NIR;
import ro.uaic.feaa.sdbis.supplychain.facturi.domain.OrdinPlata;
import ro.uaic.feaa.sdbis.supplychain.shared.AuditLogEntry;
import ro.uaic.feaa.sdbis.supplychain.shared.DocumentAtasatEntity;
import ro.uaic.feaa.sdbis.supplychain.shared.IdComanda;
import ro.uaic.feaa.sdbis.supplychain.shared.IdFurnizor;

import java.io.Serializable;
import java.util.Arrays;
import java.util.UUID;

/**
 * Spring Data REST (HATEOAS / Richardson Level 3) configuration.
 * Exposes entity identifiers in HAL payloads, registers compact projections,
 * enforces HTTP method exposure policies (immutable audit & DMS, no raw DELETE/POST/PUT bypass),
 * and binds CORS origins dynamically from configuration.
 */
@Configuration
public class SpringDataRestConfig implements RepositoryRestConfigurer {

    private final String[] allowedOriginPatterns;

    public SpringDataRestConfig(
            @Value("${cors.allowed-origin-patterns:http://localhost:[*],http://127.0.0.1:[*],https://*.supplychain.ro}") String allowedOriginPatternsRaw) {
        this.allowedOriginPatterns = Arrays.stream(allowedOriginPatternsRaw.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toArray(String[]::new);
    }

    @Override
    public void configureRepositoryRestConfiguration(RepositoryRestConfiguration config, CorsRegistry cors) {
        config.exposeIdsFor(
                ComandaAprovizionare.class,
                Furnizor.class,
                FacturaFurnizor.class,
                NIR.class,
                OrdinPlata.class,
                RaportNeconformitate.class,
                InspectieCalitate.class,
                AuditLogEntry.class,
                DocumentAtasatEntity.class
        );
        config.getProjectionConfiguration()
                .addProjection(ComandaRestSummaryProjection.class)
                .addProjection(OrdinPlataRestSummaryProjection.class);
        config.setDefaultPageSize(20);
        config.setMaxPageSize(100);
        config.setReturnBodyOnCreate(true);
        config.setReturnBodyOnUpdate(true);

        // Enforce strict HTTP method exposure:
        // 1. AuditLogEntry & DocumentAtasatEntity are strictly read-only via Data REST (immutable audit & DMS security).
        ExposureConfiguration exposure = config.getExposureConfiguration();
        HttpMethod[] allWriteMethods = {HttpMethod.POST, HttpMethod.PUT, HttpMethod.PATCH, HttpMethod.DELETE};
        for (Class<?> readOnlyType : new Class<?>[]{AuditLogEntry.class, DocumentAtasatEntity.class}) {
            exposure.forDomainType(readOnlyType)
                    .withItemExposure((meta, httpMethods) -> httpMethods.disable(allWriteMethods))
                    .withCollectionExposure((meta, httpMethods) -> httpMethods.disable(allWriteMethods));
        }

        // 2. Domain aggregates disallow raw POST/PUT/DELETE via Data REST to prevent bypassing DDD invariants & audit trail.
        HttpMethod[] unsafeAggregateWriteMethods = {HttpMethod.POST, HttpMethod.PUT, HttpMethod.DELETE};
        for (Class<?> aggregateType : new Class<?>[]{
                ComandaAprovizionare.class,
                Furnizor.class,
                FacturaFurnizor.class,
                NIR.class,
                OrdinPlata.class,
                RaportNeconformitate.class,
                InspectieCalitate.class
        }) {
            exposure.forDomainType(aggregateType)
                    .withItemExposure((meta, httpMethods) -> httpMethods.disable(unsafeAggregateWriteMethods))
                    .withCollectionExposure((meta, httpMethods) -> httpMethods.disable(unsafeAggregateWriteMethods));
        }

        cors.addMapping("/api/data-rest/**")
                .allowedOriginPatterns(allowedOriginPatterns)
                .allowedMethods("GET", "PATCH", "OPTIONS", "HEAD")
                .allowedHeaders("*")
                .exposedHeaders("Allow", "ETag", "Location", "Link", "Content-Type")
                .allowCredentials(true)
                .maxAge(3600);
    }

    @Bean
    public BackendIdConverter idComandaBackendIdConverter() {
        return new BackendIdConverter() {
            @Override
            public Serializable fromRequestId(String id, Class<?> entityType) {
                return id != null ? IdComanda.of(UUID.fromString(id)) : null;
            }

            @Override
            public String toRequestId(Serializable id, Class<?> entityType) {
                if (id instanceof IdComanda idComanda && idComanda.getValue() != null) {
                    return idComanda.getValue().toString();
                }
                return id != null ? id.toString() : null;
            }

            @Override
            public boolean supports(Class<?> delimiter) {
                return ComandaAprovizionare.class.equals(delimiter);
            }
        };
    }

    @Bean
    public BackendIdConverter idFurnizorBackendIdConverter() {
        return new BackendIdConverter() {
            @Override
            public Serializable fromRequestId(String id, Class<?> entityType) {
                return id != null ? IdFurnizor.of(UUID.fromString(id)) : null;
            }

            @Override
            public String toRequestId(Serializable id, Class<?> entityType) {
                if (id instanceof IdFurnizor idFurnizor && idFurnizor.getValue() != null) {
                    return idFurnizor.getValue().toString();
                }
                return id != null ? id.toString() : null;
            }

            @Override
            public boolean supports(Class<?> delimiter) {
                return Furnizor.class.equals(delimiter);
            }
        };
    }
}
