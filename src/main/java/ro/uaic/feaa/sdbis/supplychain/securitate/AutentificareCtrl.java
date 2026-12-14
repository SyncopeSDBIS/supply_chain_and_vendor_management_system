package ro.uaic.feaa.sdbis.supplychain.securitate;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.PostConstruct;
import jakarta.validation.Valid;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import ro.uaic.feaa.sdbis.supplychain.securitate.dto.RefreshTokenRequest;

import java.security.Principal;
import java.util.UUID;

/**
 * Legacy Authentication REST Controller (/api/auth) delegating to AuthApplicationService.
 * Canonical endpoints live under /api/v1/auth.
 */
@RestController
@RequestMapping("/api/auth")
@Tag(name = "Autentificare", description = "Authentication and user account management (Legacy alias)")
public class AutentificareCtrl {

    private static final Logger log = LoggerFactory.getLogger(AutentificareCtrl.class);

    private final UserAccountRepository userRepo;
    private final PasswordEncoder passwordEncoder;
    private final AuthApplicationService authService;

    @Value("${security.seed-default-users:false}")
    private boolean seedDefaultUsers = false;

    public AutentificareCtrl(UserAccountRepository userRepo,
                             PasswordEncoder passwordEncoder,
                             AuthApplicationService authService) {
        this.userRepo = userRepo;
        this.passwordEncoder = passwordEncoder;
        this.authService = authService;
    }

    @PostConstruct
    public void initDefaultUsers() {
        if (!seedDefaultUsers) {
            log.info("[Security] Default user seeding is disabled (security.seed-default-users=false).");
            return;
        }
        createDefaultUserIfNotExists("admin", "admin123", "admin@supplychain.ro", "System Administrator",
                RoleConstants.ROLE_ADMIN);
        createDefaultUserIfNotExists("achizitor", "achizitor123", "achizitii@supplychain.ro", "Procurement Officer",
                RoleConstants.ROLE_PROCUREMENT);
        createDefaultUserIfNotExists("inspector", "inspector123", "calitate@supplychain.ro", "Quality Inspector",
                RoleConstants.ROLE_QUALITY);
        createDefaultUserIfNotExists("contabil", "contabil123", "financiar@supplychain.ro", "Finance Controller",
                RoleConstants.ROLE_FINANCE);
        createDefaultUserIfNotExists("gestionar", "gestionar123", "depozit@supplychain.ro", "Warehouse Operator",
                RoleConstants.ROLE_WAREHOUSE);
    }

    private void createDefaultUserIfNotExists(String username, String rawPassword, String email, String fullName,
                                              String role) {
        if (!userRepo.existsByUsername(username)) {
            UserAccountEntity user = new UserAccountEntity(
                    UUID.randomUUID(),
                    username,
                    passwordEncoder.encode(rawPassword),
                    email,
                    fullName,
                    role);
            userRepo.save(user);
            log.info("[Auth Init] Created default user '{}' with role '{}'", username, role);
        }
    }

    @PostMapping("/login")
    public ResponseEntity<AuthResponse> login(@Valid @RequestBody AuthLoginRequest request) {
        return ResponseEntity.ok(authService.login(request));
    }

    @PostMapping("/register")
    public ResponseEntity<AuthResponse> register(@Valid @RequestBody AuthRegisterRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(authService.register(request));
    }

    @GetMapping("/me")
    public ResponseEntity<UserMeResponse> me(Principal principal) {
        return ResponseEntity.ok(authService.me(principal));
    }

    @PostMapping("/impersonate")
    public ResponseEntity<AuthResponse> impersonate(
            @RequestHeader(value = "Authorization", required = false) String authHeader,
            @Valid @RequestBody ImpersonateRequest request) {
        return ResponseEntity.ok(authService.impersonate(authHeader, request));
    }

    @PostMapping("/refresh")
    public ResponseEntity<AuthResponse> refresh(@Valid @RequestBody RefreshTokenRequest request) {
        return ResponseEntity.ok(authService.refresh(request));
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(
            @RequestHeader(value = "Authorization", required = false) String authHeader,
            @RequestBody(required = false) RefreshTokenRequest refreshRequest) {
        authService.logout(authHeader, refreshRequest);
        return ResponseEntity.noContent().build();
    }
}
