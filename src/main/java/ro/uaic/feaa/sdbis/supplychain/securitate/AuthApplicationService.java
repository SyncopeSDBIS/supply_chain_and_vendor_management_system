package ro.uaic.feaa.sdbis.supplychain.securitate;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import ro.uaic.feaa.sdbis.supplychain.securitate.dto.RefreshTokenRequest;

import java.security.Principal;
import java.util.Optional;
import java.util.UUID;

/**
 * Single source of truth for Enterprise Authentication & Identity workflows.
 * Shared by canonical /api/v1/auth and legacy /api/auth controllers.
 */
@Service
public class AuthApplicationService {

    private static final Logger log = LoggerFactory.getLogger(AuthApplicationService.class);

    private final UserAccountRepository userRepo;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenService jwtTokenService;

    @Value("${security.public-registration.enabled:false}")
    private boolean publicRegistrationEnabled = false;

    public AuthApplicationService(UserAccountRepository userRepo,
                                  PasswordEncoder passwordEncoder,
                                  JwtTokenService jwtTokenService) {
        this.userRepo = userRepo;
        this.passwordEncoder = passwordEncoder;
        this.jwtTokenService = jwtTokenService;
    }

    public AuthResponse login(AuthLoginRequest request) {
        Optional<UserAccountEntity> userOpt = userRepo.findByUsername(request.username().trim());
        if (userOpt.isEmpty()) {
            throw new BadCredentialsException("Invalid credentials.");
        }

        UserAccountEntity user = userOpt.get();
        if (!user.isActiv()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "User account is disabled.");
        }

        if (!passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            throw new BadCredentialsException("Invalid credentials.");
        }

        String token = jwtTokenService.generateToken(user.getUsername(), user.getRol(), user.getId().toString());
        String refreshToken = jwtTokenService.generateRefreshToken(user.getUsername(), user.getRol(), user.getId().toString());

        return new AuthResponse(
                token,
                "Bearer",
                jwtTokenService.getAccessTtlSeconds(),
                user.getUsername(),
                user.getRol(),
                user.getId(),
                user.getEmail(),
                user.getFullName(),
                refreshToken
        );
    }

    public AuthResponse register(AuthRegisterRequest request) {
        String normalizedRole = RoleConstants.normalize(request.role());
        if (normalizedRole == null || !RoleConstants.ALLOWED_ROLES.contains(normalizedRole)) {
            throw new IllegalArgumentException("Invalid role: " + request.role()
                    + ". Allowed roles: " + RoleConstants.ALLOWED_ROLES);
        }

        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        boolean isAdmin = auth != null && auth.isAuthenticated()
                && auth.getAuthorities().stream().anyMatch(a -> RoleConstants.isAdmin(a.getAuthority()));

        boolean allowedPublic = publicRegistrationEnabled && RoleConstants.PUBLIC_REGISTRATION_ROLES.contains(normalizedRole);
        if (!isAdmin && !allowedPublic) {
            throw new AccessDeniedException(
                    "Account registration for role " + normalizedRole + " requires administrator privileges.");
        }

        if (userRepo.existsByUsername(request.username().trim())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Username is already in use.");
        }

        if (userRepo.existsByEmail(request.email().trim())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Email address is already registered.");
        }

        UserAccountEntity newUser = new UserAccountEntity(
                UUID.randomUUID(),
                request.username().trim(),
                passwordEncoder.encode(request.password()),
                request.email().trim(),
                request.fullName().trim(),
                normalizedRole
        );

        userRepo.save(newUser);

        String token = jwtTokenService.generateToken(newUser.getUsername(), newUser.getRol(), newUser.getId().toString());
        String refreshToken = jwtTokenService.generateRefreshToken(newUser.getUsername(), newUser.getRol(), newUser.getId().toString());

        return new AuthResponse(
                token,
                "Bearer",
                jwtTokenService.getAccessTtlSeconds(),
                newUser.getUsername(),
                newUser.getRol(),
                newUser.getId(),
                newUser.getEmail(),
                newUser.getFullName(),
                refreshToken
        );
    }

    public UserMeResponse me(Principal principal) {
        if (principal == null) {
            throw new BadCredentialsException("Authentication required.");
        }

        Optional<UserAccountEntity> userOpt = Optional.empty();
        try {
            userOpt = userRepo.findById(UUID.fromString(principal.getName()));
        } catch (IllegalArgumentException ignored) {
        }
        if (userOpt.isEmpty()) {
            userOpt = userRepo.findByUsername(principal.getName());
        }
        if (userOpt.isEmpty()) {
            return new UserMeResponse(null, principal.getName(), null, null, null);
        }

        UserAccountEntity user = userOpt.get();
        return new UserMeResponse(
                user.getId(),
                user.getUsername(),
                user.getEmail(),
                user.getFullName(),
                user.getRol()
        );
    }

    public AuthResponse impersonate(String authHeader, ImpersonateRequest request) {
        String username = null;
        String callerRole = null;

        if (authHeader != null && authHeader.startsWith("Bearer ")) {
            String token = authHeader.substring(7).trim();
            Optional<UserAuthenticationClaims> claimsOpt = jwtTokenService.parseAndValidate(token);
            if (claimsOpt.isPresent()) {
                username = claimsOpt.get().username();
                callerRole = claimsOpt.get().role();
            }
        }

        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (username == null) {
            if (auth != null && auth.isAuthenticated() && !"anonymousUser".equals(auth.getPrincipal())) {
                username = auth.getName();
            }
        }

        if (username == null || username.isBlank() || "anonymousUser".equalsIgnoreCase(username)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED,
                    "Valid Bearer JWT authentication is required for role impersonation.");
        }

        boolean isAdmin = (callerRole != null && RoleConstants.isAdmin(callerRole))
                || (auth != null && auth.isAuthenticated()
                && auth.getAuthorities().stream().anyMatch(a -> RoleConstants.isAdmin(a.getAuthority())));

        if (!isAdmin) {
            log.warn("[SECURITY AUDIT] Unauthorized impersonation attempt by user '{}'", username);
            throw new AccessDeniedException("Only ROLE_ADMIN users are permitted to impersonate roles.");
        }

        String targetRole = RoleConstants.normalize(request.targetRole());
        if (targetRole == null || !RoleConstants.ALLOWED_ROLES.contains(targetRole)) {
            throw new IllegalArgumentException("Invalid target role: " + request.targetRole()
                    + ". Allowed roles: " + RoleConstants.ALLOWED_ROLES);
        }

        UserAccountEntity user = resolveActiveUser(username);
        String newToken = jwtTokenService.generateToken(user.getUsername(), targetRole, user.getId().toString());
        log.warn("[SECURITY AUDIT] Administrator '{}' (ID: {}) impersonated role '{}'",
                user.getUsername(), user.getId(), targetRole);

        return new AuthResponse(
                newToken,
                "Bearer",
                jwtTokenService.getAccessTtlSeconds(),
                user.getUsername(),
                targetRole,
                user.getId(),
                user.getEmail(),
                user.getFullName(),
                null
        );
    }

    public AuthResponse refresh(RefreshTokenRequest request) {
        String rawRefreshToken = request.refreshToken().trim();
        Optional<UserAuthenticationClaims> claimsOpt = jwtTokenService.parseAndValidateRefreshToken(rawRefreshToken);
        if (claimsOpt.isEmpty()) {
            throw new BadCredentialsException("Refresh token is invalid, revoked, or expired.");
        }

        UserAuthenticationClaims claims = claimsOpt.get();
        UserAccountEntity user = resolveActiveUser(claims.username());

        jwtTokenService.revokeToken(rawRefreshToken);
        String newAccessToken = jwtTokenService.generateToken(user.getUsername(), user.getRol(), user.getId().toString());
        String newRefreshToken = jwtTokenService.generateRefreshToken(user.getUsername(), user.getRol(), user.getId().toString());

        return new AuthResponse(
                newAccessToken,
                "Bearer",
                jwtTokenService.getAccessTtlSeconds(),
                user.getUsername(),
                user.getRol(),
                user.getId(),
                user.getEmail(),
                user.getFullName(),
                newRefreshToken
        );
    }

    public void logout(String authHeader, RefreshTokenRequest refreshRequest) {
        jwtTokenService.revokeToken(authHeader);
        if (refreshRequest != null && refreshRequest.refreshToken() != null) {
            jwtTokenService.revokeToken(refreshRequest.refreshToken());
        }
        SecurityContextHolder.clearContext();
    }

    private UserAccountEntity resolveActiveUser(String identifier) {
        Optional<UserAccountEntity> userOpt = userRepo.findByUsername(identifier);
        if (userOpt.isEmpty()) {
            try {
                userOpt = userRepo.findById(UUID.fromString(identifier));
            } catch (IllegalArgumentException ignored) {
            }
        }
        return userOpt
                .filter(UserAccountEntity::isActiv)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN,
                        "User account does not exist or is disabled."));
    }
}
