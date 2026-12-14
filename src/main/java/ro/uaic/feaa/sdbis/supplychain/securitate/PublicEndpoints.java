package ro.uaic.feaa.sdbis.supplychain.securitate;

import java.util.ArrayList;
import java.util.List;

/**
 * Single source of truth for public (unauthenticated) HTTP endpoints shared between
 * Spring Security (SecurityConfig) and RbacSecurityFilter, preventing configuration drift.
 */
public final class PublicEndpoints {

    public static final String[] AUTH_PUBLIC = {
            "/auth/login",
            "/api/auth/login",
            "/api/v1/auth/login",
            "/auth/refresh",
            "/api/auth/refresh",
            "/api/v1/auth/refresh",
            "/auth/logout",
            "/api/auth/logout",
            "/api/v1/auth/logout"
    };

    public static final String[] REGISTRATION_PATHS = {
            "/auth/register",
            "/api/auth/register",
            "/api/v1/auth/register"
    };

    public static final String[] WEBHOOK_PUBLIC = {
            "/webhooks/**",
            "/api/webhooks/**",
            "/api/v1/webhooks/**",
            "/api/payments/webhook",
            "/api/v1/payments/webhook",
            "/ordine-plata/webhook-banca",
            "/api/ordine-plata/webhook-banca",
            "/api/v1/facturi/ordine-plata/webhook-banca",
            "/plati/webhook-banca",
            "/api/plati/webhook-banca",
            "/facturi/webhook-banca",
            "/api/facturi/webhook-banca"
    };

    public static final String[] ACTUATOR_PUBLIC = {
            "/actuator/health",
            "/actuator/health/**",
            "/actuator/info"
    };

    public static final String[] DEV_ONLY_PUBLIC = {
            "/swagger-ui/**",
            "/swagger-ui.html",
            "/v3/api-docs/**",
            "/api-docs/**",
            "/h2-console/**"
    };

    private PublicEndpoints() {
    }

    public static String[] resolvePermitAllMatchers(boolean isProd, boolean publicRegistrationEnabled) {
        List<String> matchers = new ArrayList<>();
        matchers.addAll(List.of(AUTH_PUBLIC));
        matchers.addAll(List.of(WEBHOOK_PUBLIC));
        matchers.addAll(List.of(ACTUATOR_PUBLIC));
        if (publicRegistrationEnabled && !isProd) {
            matchers.addAll(List.of(REGISTRATION_PATHS));
        }
        if (!isProd) {
            matchers.addAll(List.of(DEV_ONLY_PUBLIC));
        }
        return matchers.toArray(String[]::new);
    }

    public static boolean isPublicNormalizedUri(String normalizedUri, boolean isProd, boolean publicRegistrationEnabled) {
        if (normalizedUri == null || normalizedUri.isBlank()) {
            return false;
        }

        boolean isAuthPublic = normalizedUri.equals("/api/auth/login") || normalizedUri.equals("/auth/login")
                || normalizedUri.equals("/api/auth/refresh") || normalizedUri.equals("/auth/refresh")
                || normalizedUri.equals("/api/auth/logout") || normalizedUri.equals("/auth/logout");

        boolean isRegistrationPublic = publicRegistrationEnabled && !isProd
                && (normalizedUri.equals("/api/auth/register") || normalizedUri.equals("/auth/register"));

        boolean isWebhookPublic = normalizedUri.startsWith("/api/webhooks")
                || normalizedUri.startsWith("/webhooks")
                || normalizedUri.equals("/api/payments/webhook")
                || normalizedUri.equals("/api/ordine-plata/webhook-banca")
                || normalizedUri.equals("/ordine-plata/webhook-banca")
                || normalizedUri.equals("/api/plati/webhook-banca")
                || normalizedUri.equals("/plati/webhook-banca")
                || normalizedUri.equals("/api/facturi/webhook-banca")
                || normalizedUri.equals("/facturi/webhook-banca")
                || normalizedUri.equals("/api/facturi/ordine-plata/webhook-banca");

        boolean isActuatorPublic = normalizedUri.equals("/actuator/health")
                || normalizedUri.startsWith("/actuator/health/")
                || normalizedUri.equals("/actuator/info");

        boolean isDevOnlyPublic = !isProd && (normalizedUri.startsWith("/swagger")
                || normalizedUri.startsWith("/v3/api-docs")
                || normalizedUri.startsWith("/api-docs")
                || normalizedUri.startsWith("/h2-console"));

        return isAuthPublic || isRegistrationPublic || isWebhookPublic || isActuatorPublic || isDevOnlyPublic;
    }

    public static boolean isAuthRateLimitedUri(String uri) {
        if (uri == null) {
            return false;
        }
        String normalized = uri.replaceAll("/+", "/");
        return normalized.endsWith("/auth/login")
                || normalized.endsWith("/auth/register")
                || normalized.endsWith("/auth/refresh");
    }
}
