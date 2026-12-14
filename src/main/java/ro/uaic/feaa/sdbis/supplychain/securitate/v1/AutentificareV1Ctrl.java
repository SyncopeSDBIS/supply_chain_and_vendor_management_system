package ro.uaic.feaa.sdbis.supplychain.securitate.v1;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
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

/**
 * Enterprise Canonical Authentication & Identity REST Controller (V1).
 * Delegates all security workflows to AuthApplicationService.
 */
@RestController
@RequestMapping("/api/v1/auth")
@Tag(name = "Autentificare V1", description = "Authentication and identity management (REST Canonical V1)")
public class AutentificareV1Ctrl {

    private final AuthApplicationService authService;

    public AutentificareV1Ctrl(AuthApplicationService authService) {
        this.authService = authService;
    }

    @PostMapping("/login")
    @Operation(summary = "Authenticate with username and password credentials")
    public ResponseEntity<AuthResponse> login(@Valid @RequestBody AuthLoginRequest request) {
        return ResponseEntity.ok(authService.login(request));
    }

    @PostMapping("/register")
    @Operation(summary = "Register a new user account (requires ROLE_ADMIN by default)")
    public ResponseEntity<AuthResponse> register(@Valid @RequestBody AuthRegisterRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(authService.register(request));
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
    @Operation(summary = "Rotate and refresh JWT access token using a valid refresh token (typ=refresh)")
    public ResponseEntity<AuthResponse> refresh(@Valid @RequestBody RefreshTokenRequest request) {
        return ResponseEntity.ok(authService.refresh(request));
    }

    @PostMapping("/logout")
    @Operation(summary = "Revoke active JWT access/refresh tokens in the persistent blocklist")
    public ResponseEntity<Void> logout(
            @RequestHeader(value = "Authorization", required = false) String authHeader,
            @RequestBody(required = false) RefreshTokenRequest refreshRequest) {
        authService.logout(authHeader, refreshRequest);
        return ResponseEntity.noContent().build();
    }
}
