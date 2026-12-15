package ro.uaic.feaa.sdbis.supplychain.infrastructure.configuration;

import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.io.IOException;

/**
 * Filter adding RFC 8594 standard Deprecation and Sunset headers to all legacy (non-/api/v1/) API routes (FIX REST-FAZA-4).
 * Ensures zero breaking changes for existing UI clients while signaling API consumers to migrate to /api/v1/...
 */
@Component
@Order(2)
public class LegacyApiDeprecationFilter implements Filter {

    private static final String SUNSET_DATE = "Fri, 31 Dec 2027 23:59:59 GMT";
    private static final String DEPRECATION_TIMESTAMP = "@1793577600";

    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        HttpServletRequest httpRequest = (HttpServletRequest) request;
        HttpServletResponse httpResponse = (HttpServletResponse) response;

        String uri = httpRequest.getRequestURI();

        // Skip internal/documentation endpoints, clean /api/v1 endpoints, and active Spring Data REST HATEOAS endpoints
        boolean isInternal = uri.startsWith("/actuator")
                || uri.startsWith("/swagger")
                || uri.startsWith("/v3/api-docs")
                || uri.startsWith("/api-docs")
                || uri.startsWith("/h2-console")
                || uri.startsWith("/api/data-rest");

        boolean isV1 = uri.startsWith("/api/v1");

        if (!isInternal && !isV1) {
            httpResponse.setHeader("Deprecation", DEPRECATION_TIMESTAMP);
            httpResponse.setHeader("Sunset", SUNSET_DATE);

            String successorPath = resolveV1Successor(uri);
            httpResponse.setHeader("Link", "<" + successorPath + ">; rel=\"successor-version\"");
        }

        chain.doFilter(request, response);
    }

    private String resolveV1Successor(String uri) {
        String path = uri.startsWith("/api/") ? uri.substring(4) : uri;
        if (path.startsWith("/comenzi") || path.startsWith("/workflows/comenzi")) {
            return "/api/v1/comenzi";
        }
        if (path.startsWith("/facturi") || path.startsWith("/workflows/facturi")) {
            return "/api/v1/facturi";
        }
        if (path.startsWith("/nir")) {
            return "/api/v1/facturi/nir";
        }
        if (path.startsWith("/ordine-plata")) {
            return "/api/v1/facturi/ordine-plata";
        }
        if (path.startsWith("/furnizori") || path.startsWith("/inspectii") || path.startsWith("/inspectori") || path.startsWith("/ncr") || path.startsWith("/calitate")) {
            return "/api/v1/calitate";
        }
        if (path.startsWith("/system/dlq")) {
            return "/api/v1/system/dlq";
        }
        if (path.startsWith("/audit")) {
            return "/api/v1/audit";
        }
        if (path.startsWith("/documente")) {
            return "/api/v1/documente";
        }
        if (path.startsWith("/utilizatori")) {
            return "/api/v1/utilizatori";
        }
        if (path.startsWith("/auth")) {
            return "/api/v1/auth";
        }
        return "/api/v1";
    }
}
