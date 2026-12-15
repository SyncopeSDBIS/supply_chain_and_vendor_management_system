package ro.uaic.feaa.sdbis.supplychain.securitate;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Filtru Zero-Trust RBAC ce inspecteaza fie tokenul criptografic JWT
 * (Authorization: Bearer <token>),
 * fie headerul de compatibilitate X-User-Role (ex: ROLE_PROCUREMENT,
 * ROLE_FINANCE, etc.).
 * Implements Least Privilege principle and returns HTTP 403 Forbidden on RBAC
 * policy violations
 * or HTTP 401 Unauthorized when token is invalid or missing in hardened mode.
 */
@Component
public class RbacSecurityFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(RbacSecurityFilter.class);

    private static final Set<String> COMENZI_ROLES = Set.of(
            RoleConstants.ROLE_ADMIN,
            RoleConstants.ROLE_PROCUREMENT,
            RoleConstants.ROLE_WAREHOUSE);
    private static final Set<String> CALITATE_ROLES = Set.of(
            RoleConstants.ROLE_ADMIN,
            RoleConstants.ROLE_QUALITY);
    private static final Set<String> FACTURI_ROLES = Set.of(
            RoleConstants.ROLE_ADMIN,
            RoleConstants.ROLE_FINANCE);
    private static final Set<String> AUDIT_ROLES = Set.of(
            RoleConstants.ROLE_ADMIN,
            RoleConstants.ROLE_PROCUREMENT,
            RoleConstants.ROLE_FINANCE,
            RoleConstants.ROLE_QUALITY);
    private static final Set<String> DOC_ROLES = RoleConstants.ALLOWED_ROLES;
    private static final Set<String> RECEPTIE_ROLES = Set.of(
            RoleConstants.ROLE_WAREHOUSE);

    private final JwtTokenService jwtTokenService;
    private final ObjectMapper objectMapper;

    @Value("${security.mock-headers.enabled:false}")
    private boolean mockHeadersEnabled = false;

    @Value("${security.allow-anonymous-fallback:false}")
    private boolean allowAnonymousFallback = false;

    @Value("${security.public-registration.enabled:false}")
    private boolean publicRegistrationEnabled = false;

    private final boolean isProd;

    public RbacSecurityFilter(JwtTokenService jwtTokenService) {
        this(jwtTokenService, null, null);
    }

    public RbacSecurityFilter(JwtTokenService jwtTokenService, ObjectMapper objectMapper) {
        this(jwtTokenService, objectMapper, null);
    }

    @Autowired
    public RbacSecurityFilter(JwtTokenService jwtTokenService,
            @Autowired(required = false) ObjectMapper objectMapper,
            @Autowired(required = false) Environment environment) {
        this.jwtTokenService = jwtTokenService;
        this.objectMapper = objectMapper != null ? objectMapper : new ObjectMapper();
        this.isProd = environment != null && environment.acceptsProfiles(Profiles.of("prod"));
    }

    public void setMockHeadersEnabled(boolean mockHeadersEnabled) {
        this.mockHeadersEnabled = mockHeadersEnabled;
    }

    public void setAllowAnonymousFallback(boolean allowAnonymousFallback) {
        this.allowAnonymousFallback = allowAnonymousFallback;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest httpRequest,
            HttpServletResponse httpResponse,
            FilterChain chain)
            throws IOException, ServletException {
        String uri = httpRequest.getRequestURI();

        // 1. Rute publice: autentificare, documentatie, webhooks, health, documente
        // atasate
        if (isPublicRoute(uri)) {
            chain.doFilter(httpRequest, httpResponse);
            return;
        }

        // 2. Extract role and userId from JWT (Bearer token) or strictly from Mock
        // Headers if enabled
        String authHeader = httpRequest.getHeader("Authorization");
        String normalizedRole = null;
        String userId = null;

        if (authHeader != null && authHeader.startsWith("Bearer ")) {
            String token = authHeader.substring(7).trim();
            Optional<UserAuthenticationClaims> claimsOpt = jwtTokenService.parseAndValidate(token);
            if (claimsOpt.isPresent()) {
                UserAuthenticationClaims claims = claimsOpt.get();
                normalizedRole = claims.role();
                userId = (claims.userId() != null && !claims.userId().isBlank())
                        ? claims.userId()
                        : claims.username();
            } else {
                writeJsonError(httpResponse, HttpServletResponse.SC_UNAUTHORIZED, "Unauthorized",
                        "Invalid or expired JWT token.");
                return;
            }
        } else if (mockHeadersEnabled && !isProd) {
            String roleHeader = httpRequest.getHeader("X-User-Role");
            String rawUserId = httpRequest.getHeader("X-User-Id");
            if (roleHeader != null && !roleHeader.isBlank()) {
                log.warn(
                        "[RBAC Security Notice] Request for '{}' uses unsigned mock header 'X-User-Role'. This option is allowed exclusively in tests.",
                        uri);
                normalizedRole = roleHeader.trim();
                userId = (rawUserId != null && !rawUserId.isBlank()) ? rawUserId.trim()
                        : "mock-" + normalizedRole.toLowerCase().replace("role_", "");
            }
        } else {
            String roleHeader = httpRequest.getHeader("X-User-Role");
            if (roleHeader != null && !roleHeader.isBlank()) {
                log.warn(
                        "[RBAC Alert] Header 'X-User-Role' is strictly blocked in the current security profile (mock-headers.enabled=false or prod).");
            }
        }

        if (userId == null || userId.isBlank()) {
            userId = "authenticated-user";
        }

        // 3. Anonymous fallback or rejection if no valid role present
        if (normalizedRole == null || normalizedRole.isBlank()) {
            if (allowAnonymousFallback && !isProd) {
                log.debug("[RBAC Compatibility] Anonymous request authorized implicitly for local testing: {}", uri);
                normalizedRole = "ROLE_ADMIN";
            } else {
                log.warn(
                        "[RBAC Security Alert] Unauthorized request on protected resource '{}'. Missing valid JWT token.",
                        uri);
                writeJsonError(httpResponse, HttpServletResponse.SC_UNAUTHORIZED, "Unauthorized",
                        "Bearer JWT authentication is required to access this resource.");
                return;
            }
        }

        // 4. Se aplica regulile de autorizare RBAC
        normalizedRole = normalizedRole.trim().toUpperCase();
        if (!normalizedRole.startsWith("ROLE_")) {
            normalizedRole = "ROLE_" + normalizedRole;
        }

        boolean denied = false;
        String requiredRolesDescription = "";

        String normalizedUri = normalizeApiUri(uri);

        if (normalizedUri.startsWith("/api/workflows/comenzi") || normalizedUri.startsWith("/workflows/comenzi")) {
            if (!COMENZI_ROLES.contains(normalizedRole) && !CALITATE_ROLES.contains(normalizedRole)) {
                denied = true;
                requiredRolesDescription = COMENZI_ROLES.toString() + " or " + CALITATE_ROLES.toString();
            }
        } else if (normalizedUri.startsWith("/api/comenzi/export") || normalizedUri.startsWith("/comenzi/export")) {
            if (!COMENZI_ROLES.contains(normalizedRole) && !AUDIT_ROLES.contains(normalizedRole)
                    && !FACTURI_ROLES.contains(normalizedRole)) {
                denied = true;
                requiredRolesDescription = COMENZI_ROLES.toString() + " or " + AUDIT_ROLES.toString() + " or "
                        + FACTURI_ROLES.toString();
            }
        } else if ((normalizedUri.startsWith("/api/comenzi/") || normalizedUri.startsWith("/comenzi/"))
                && normalizedUri.contains("/loturi/")) {
            if (!COMENZI_ROLES.contains(normalizedRole) && !CALITATE_ROLES.contains(normalizedRole)) {
                denied = true;
                requiredRolesDescription = COMENZI_ROLES.toString() + " or " + CALITATE_ROLES.toString();
            }
        } else if (normalizedUri.startsWith("/api/comenzi") || normalizedUri.startsWith("/comenzi")) {
            if (!COMENZI_ROLES.contains(normalizedRole)) {
                denied = true;
                requiredRolesDescription = COMENZI_ROLES.toString();
            }
        } else if (normalizedUri.startsWith("/api/loturi") || normalizedUri.startsWith("/loturi")
                || normalizedUri.startsWith("/api/expedieri") || normalizedUri.startsWith("/expedieri")) {
            if (!COMENZI_ROLES.contains(normalizedRole) && !CALITATE_ROLES.contains(normalizedRole)) {
                denied = true;
                requiredRolesDescription = COMENZI_ROLES.toString() + " or " + CALITATE_ROLES.toString();
            }
        } else if (normalizedUri.startsWith("/api/facturi/nir") || normalizedUri.startsWith("/api/nir")
                || normalizedUri.startsWith("/nir")) {
            if (!FACTURI_ROLES.contains(normalizedRole) && !COMENZI_ROLES.contains(normalizedRole)) {
                denied = true;
                requiredRolesDescription = FACTURI_ROLES.toString() + " or " + COMENZI_ROLES.toString();
            }
        } else if (normalizedUri.startsWith("/api/workflows/facturi") || normalizedUri.startsWith("/workflows/facturi")
                || normalizedUri.startsWith("/api/facturi") || normalizedUri.startsWith("/facturi")
                || normalizedUri.startsWith("/api/ordine-plata") || normalizedUri.startsWith("/ordine-plata")) {
            if (!FACTURI_ROLES.contains(normalizedRole)) {
                denied = true;
                requiredRolesDescription = FACTURI_ROLES.toString();
            }
        } else if (normalizedUri.startsWith("/api/inspectii") || normalizedUri.startsWith("/inspectii")
                || normalizedUri.startsWith("/api/calitate") || normalizedUri.startsWith("/calitate")
                || normalizedUri.startsWith("/api/furnizori") || normalizedUri.startsWith("/furnizori")
                || normalizedUri.startsWith("/api/inspectori") || normalizedUri.startsWith("/inspectori")
                || normalizedUri.startsWith("/api/ncr") || normalizedUri.startsWith("/ncr")) {
            boolean isSupplierRoute = normalizedUri.startsWith("/api/furnizori")
                    || normalizedUri.startsWith("/furnizori")
                    || normalizedUri.startsWith("/api/calitate/furnizori");
            boolean isInspectionRoute = normalizedUri.startsWith("/api/inspectii")
                    || normalizedUri.startsWith("/inspectii")
                    || normalizedUri.startsWith("/api/calitate/inspectii");
            if (isSupplierRoute && COMENZI_ROLES.contains(normalizedRole)) {
                // allowed for procurement buyers
            } else if (isInspectionRoute && RECEPTIE_ROLES.contains(normalizedRole)) {
                // allowed for receiving / warehouse operators initiating quality inspections
            } else if (!CALITATE_ROLES.contains(normalizedRole)) {
                denied = true;
                requiredRolesDescription = CALITATE_ROLES.toString()
                        + (isSupplierRoute ? " or " + COMENZI_ROLES.toString() : "");
            }
        } else if (normalizedUri.startsWith("/api/documente") || normalizedUri.startsWith("/documente")) {
            if (!DOC_ROLES.contains(normalizedRole)) {
                denied = true;
                requiredRolesDescription = DOC_ROLES.toString();
            }
        } else if (normalizedUri.startsWith("/api/audit") || normalizedUri.startsWith("/audit")) {
            if (!AUDIT_ROLES.contains(normalizedRole)) {
                denied = true;
                requiredRolesDescription = AUDIT_ROLES.toString();
            }
        } else if (normalizedUri.startsWith("/api/payments") || normalizedUri.startsWith("/payments")) {
            if (!FACTURI_ROLES.contains(normalizedRole)) {
                denied = true;
                requiredRolesDescription = FACTURI_ROLES.toString();
            }
        } else if (normalizedUri.equals("/api/fx/refresh") || normalizedUri.startsWith("/api/fx/refresh/")) {
            if (!FACTURI_ROLES.contains(normalizedRole)) {
                denied = true;
                requiredRolesDescription = FACTURI_ROLES.toString();
            }
        } else if (normalizedUri.startsWith("/api/fx") || normalizedUri.startsWith("/api/metadata")
                || normalizedUri.startsWith("/api/dashboard")) {
            if (!DOC_ROLES.contains(normalizedRole)) {
                denied = true;
                requiredRolesDescription = DOC_ROLES.toString();
            }
        } else if (normalizedUri.startsWith("/api/auth/logout") || normalizedUri.startsWith("/auth/logout")
                || normalizedUri.startsWith("/api/auth/me") || normalizedUri.startsWith("/auth/me")) {
            // Allowed for all authenticated users regardless of role
        } else {
            // FIX SEC-03: Deny by Default (Zero-Trust) principle for administrative and
            // unrecognized routes (/api/utilizatori, /api/system/**, /api/data-rest/**, /actuator/**)
            if (!RoleConstants.ROLE_ADMIN.equals(normalizedRole)) {
                denied = true;
                requiredRolesDescription = "[" + RoleConstants.ROLE_ADMIN + "]";
            }
        }

        if (denied) {
            log.warn("[RBAC] Access denied: User '{}' with role '{}' tried to access '{}'. Required roles: {}",
                    userId, normalizedRole, uri, requiredRolesDescription);
            writeJsonError(httpResponse, HttpServletResponse.SC_FORBIDDEN, "Forbidden",
                    "Access denied. Insufficient permissions for the requested resource.");
            return;
        }

        List<SimpleGrantedAuthority> authorities = Collections
                .singletonList(new SimpleGrantedAuthority(normalizedRole));
        UsernamePasswordAuthenticationToken authentication = new UsernamePasswordAuthenticationToken(userId, null,
                authorities);
        SecurityContextHolder.getContext().setAuthentication(authentication);

        try {
            chain.doFilter(httpRequest, httpResponse);
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    private void writeJsonError(HttpServletResponse response, int status, String error, String message)
            throws IOException {
        response.setStatus(status);
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("type", "about:blank");
        body.put("title", error);
        body.put("status", status);
        body.put("detail", message);
        body.put("error", error);
        body.put("message", message);
        body.put("timestamp", Instant.now().toString());
        String requestId = MDC.get("requestId");
        if (requestId != null && !requestId.isBlank()) {
            body.put("requestId", requestId);
        }
        response.getWriter().write(objectMapper.writeValueAsString(body));
    }

    private String normalizeApiUri(String uri) {
        if (uri == null) {
            return "";
        }
        String normalized = uri.replaceAll("/+", "/");
        if (normalized.startsWith("/api/v1/")) {
            return "/api/" + normalized.substring("/api/v1/".length());
        }
        if (normalized.equals("/api/v1")) {
            return "/api";
        }
        return normalized;
    }

    private boolean isPublicRoute(String uri) {
        String normalizedUri = normalizeApiUri(uri);
        return PublicEndpoints.isPublicNormalizedUri(normalizedUri, isProd, publicRegistrationEnabled);
    }
}
