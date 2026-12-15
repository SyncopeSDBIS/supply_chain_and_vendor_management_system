package ro.uaic.feaa.sdbis.supplychain.securitate.v1;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import ro.uaic.feaa.sdbis.supplychain.securitate.AuthApplicationService;
import ro.uaic.feaa.sdbis.supplychain.securitate.AuthLoginRequest;
import ro.uaic.feaa.sdbis.supplychain.securitate.AuthRegisterRequest;
import ro.uaic.feaa.sdbis.supplychain.securitate.AuthResponse;
import ro.uaic.feaa.sdbis.supplychain.securitate.ImpersonateRequest;
import ro.uaic.feaa.sdbis.supplychain.securitate.UserMeResponse;
import ro.uaic.feaa.sdbis.supplychain.securitate.dto.RefreshTokenRequest;

import java.security.Principal;
import java.time.Duration;

/**
 * Enterprise Canonical Authentication & Identity REST Controller (V1).
 * Delegates all security workflows to AuthApplicationService and issues HttpOnly; SameSite=Strict
 * refresh cookies for browser clients while remaining backwards-compatible with JSON refresh bodies.
 */
@RestController
@RequestMapping("/api/v1/auth")
@Tag(name = "Autentificare V1", description = "Authentication and identity management (REST Canonical V1)")
public class AutentificareV1Ctrl {

    public static final String REFRESH_COOKIE_NAME = "trident_refresh_token";
    private static final Duration REFRESH_COOKIE_TTL = Duration.ofDays(7);

    private final AuthApplicationService authService;
    private final boolean isProd;
    private final boolean exposeRefreshTokenInBody;

    public AutentificareV1Ctrl(AuthApplicationService authService) {
        this(authService, null, true);
    }

    @Autowired
    public AutentificareV1Ctrl(AuthApplicationService authService,
                               @Autowired(required = false) Environment environment,
                               @Value("${security.auth.expose-refresh-token-in-body:true}") boolean exposeRefreshTokenInBody) {
        this.authService = authService;
        this.isProd = environment != null && environment.acceptsProfiles(Profiles.of("prod"));
        this.exposeRefreshTokenInBody = exposeRefreshTokenInBody;
    }

    @PostMapping("/login")
    @Operation(summary = "Authenticate with username and password credentials")
    public ResponseEntity<AuthResponse> login(@Valid @RequestBody AuthLoginRequest request,
                                              HttpServletRequest httpRequest) {
        AuthResponse response = authService.login(request);
        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, buildRefreshCookie(response.refreshToken(), httpRequest).toString())
                .body(sanitizeBodyForCookieMode(response));
    }

    @PostMapping("/register")
    @Operation(summary = "Register a new user account (requires ROLE_ADMIN by default)")
    public ResponseEntity<AuthResponse> register(@Valid @RequestBody AuthRegisterRequest request,
                                                 HttpServletRequest httpRequest) {
        AuthResponse response = authService.register(request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .header(HttpHeaders.SET_COOKIE, buildRefreshCookie(response.refreshToken(), httpRequest).toString())
                .body(sanitizeBodyForCookieMode(response));
    }

    @GetMapping("/me")
    @Operation(summary = "Get the currently authenticated user profile")
    public ResponseEntity<UserMeResponse> me(Principal principal) {
        return ResponseEntity.ok(authService.me(principal));
    }

    @PostMapping("/impersonate")
    @Operation(summary = "Switch active role context (impersonation) - Requires ROLE_ADMIN")
    public ResponseEntity<AuthResponse> impersonate(
            @RequestHeader(value = "Authorization", required = false) String authHeader,
            @Valid @RequestBody ImpersonateRequest request) {
        return ResponseEntity.ok(authService.impersonate(authHeader, request));
    }

    @PostMapping("/refresh")
    @Operation(summary = "Rotate and refresh JWT access token using HttpOnly refresh cookie or JSON refresh token")
    public ResponseEntity<AuthResponse> refresh(
            @CookieValue(name = REFRESH_COOKIE_NAME, required = false) String cookieRefreshToken,
            @RequestBody(required = false) RefreshTokenRequest request,
            HttpServletRequest httpRequest) {
        String rawRefreshToken = (cookieRefreshToken != null && !cookieRefreshToken.isBlank())
                ? cookieRefreshToken
                : (request != null ? request.refreshToken() : null);
        AuthResponse response = authService.refresh(rawRefreshToken);
        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, buildRefreshCookie(response.refreshToken(), httpRequest).toString())
                .body(sanitizeBodyForCookieMode(response));
    }

    @PostMapping("/logout")
    @Operation(summary = "Revoke active JWT access/refresh tokens in the persistent blocklist and clear refresh cookie")
    public ResponseEntity<Void> logout(
            @RequestHeader(value = "Authorization", required = false) String authHeader,
            @CookieValue(name = REFRESH_COOKIE_NAME, required = false) String cookieRefreshToken,
            @RequestBody(required = false) RefreshTokenRequest refreshRequest,
            HttpServletRequest httpRequest) {
        String refreshToken = (cookieRefreshToken != null && !cookieRefreshToken.isBlank())
                ? cookieRefreshToken
                : (refreshRequest != null ? refreshRequest.refreshToken() : null);
        authService.logout(authHeader, refreshToken);
        return ResponseEntity.noContent()
                .header(HttpHeaders.SET_COOKIE, buildClearRefreshCookie(httpRequest).toString())
                .build();
    }

    private AuthResponse sanitizeBodyForCookieMode(AuthResponse response) {
        if (exposeRefreshTokenInBody || response == null) {
            return response;
        }
        return new AuthResponse(
                response.token(),
                response.tokenType(),
                response.expiresIn(),
                response.username(),
                response.role(),
                response.userId(),
                response.email(),
                response.fullName(),
                null
        );
    }

    private ResponseCookie buildRefreshCookie(String token, HttpServletRequest request) {
        boolean secure = isProd || (request != null && request.isSecure());
        return ResponseCookie.from(REFRESH_COOKIE_NAME, token != null ? token : "")
                .httpOnly(true)
                .secure(secure)
                .sameSite("Strict")
                .path("/api/v1/auth")
                .maxAge(REFRESH_COOKIE_TTL)
                .build();
    }

    private ResponseCookie buildClearRefreshCookie(HttpServletRequest request) {
        boolean secure = isProd || (request != null && request.isSecure());
        return ResponseCookie.from(REFRESH_COOKIE_NAME, "")
                .httpOnly(true)
                .secure(secure)
                .sameSite("Strict")
                .path("/api/v1/auth")
                .maxAge(0)
                .build();
    }
}
