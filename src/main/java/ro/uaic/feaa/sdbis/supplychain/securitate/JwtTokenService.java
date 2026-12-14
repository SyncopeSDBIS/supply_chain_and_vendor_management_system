package ro.uaic.feaa.sdbis.supplychain.securitate;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.stereotype.Service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Service for generating and validating JWT tokens (RFC 7519 HMAC-SHA256)
 * with explicit header algorithm validation, short-lived access tokens,
 * refresh token separation, and persistent jti revocation support.
 */
@Service
public class JwtTokenService {

    private static final Logger log = LoggerFactory.getLogger(JwtTokenService.class);
    private static final String HMAC_ALGO = "HmacSHA256";
    private static final String EXPECTED_JWT_ALG = "HS256";
    private static final String EXPECTED_JWT_TYP = "JWT";
    private static final String ISSUER = "trident-supplychain-erp";
    private static final long DEFAULT_ACCESS_TTL_SECONDS = 1800; // 30 minutes
    private static final long REFRESH_EXPIRATION_SECONDS = 604800; // 7 days
    private static final String TOKEN_TYPE_ACCESS = "access";
    private static final String TOKEN_TYPE_REFRESH = "refresh";
    private static final int MAX_REVOKED_TOKENS = 10_000;

    private final byte[] secretKeyBytes;
    private final ObjectMapper objectMapper;
    private final ObjectProvider<RevokedTokenRepository> revokedTokenRepositoryProvider;
    private final long accessTtlSeconds;
    private final Map<String, Long> revokedTokensByJti = new ConcurrentHashMap<>();

    public JwtTokenService(
            @Value("${jwt.secret:${JWT_SECRET:}}") String secret,
            ObjectMapper objectMapper) {
        this(secret, DEFAULT_ACCESS_TTL_SECONDS, objectMapper, null, null);
    }

    public JwtTokenService(
            @Value("${jwt.secret:${JWT_SECRET:}}") String secret,
            ObjectMapper objectMapper,
            Environment environment) {
        this(secret, DEFAULT_ACCESS_TTL_SECONDS, objectMapper, environment, null);
    }

    @Autowired
    public JwtTokenService(
            @Value("${jwt.secret:${JWT_SECRET:}}") String secret,
            @Value("${jwt.access-ttl-seconds:1800}") long accessTtlSeconds,
            ObjectMapper objectMapper,
            @Autowired(required = false) Environment environment,
            @Autowired(required = false) ObjectProvider<RevokedTokenRepository> revokedTokenRepositoryProvider) {
        boolean isProd = environment != null && environment.acceptsProfiles(Profiles.of("prod"));
        boolean isWeakOrMissing = secret == null || secret.trim().length() < 32
                || secret.trim().startsWith("mock_")
                || secret.trim().contains("production-quality-2026")
                || secret.trim().contains("do-not-use-in-prod");

        if (isWeakOrMissing) {
            if (isProd) {
                throw new IllegalStateException(
                        "FATAL [CRIT-04]: JWT_SECRET environment variable (minimum 32 chars / 256 bits) is mandatory in 'prod' profile.");
            }
            log.warn("[Security Alert] JWT key (${jwt.secret}) is missing or below 256 bits in non-prod profile. "
                    + "Generating an ephemeral random key per process (sessions will not survive restarts).");
            byte[] ephemeral = new byte[32];
            new SecureRandom().nextBytes(ephemeral);
            this.secretKeyBytes = ephemeral;
        } else {
            this.secretKeyBytes = secret.trim().getBytes(StandardCharsets.UTF_8);
        }
        this.accessTtlSeconds = accessTtlSeconds > 0 ? accessTtlSeconds : DEFAULT_ACCESS_TTL_SECONDS;
        this.objectMapper = objectMapper;
        this.revokedTokenRepositoryProvider = revokedTokenRepositoryProvider;
    }

    public long getAccessTtlSeconds() {
        return accessTtlSeconds;
    }

    public String generateToken(String username, String role, String userId) {
        return generateTokenInternal(username, role, userId, TOKEN_TYPE_ACCESS, accessTtlSeconds);
    }

    public String generateRefreshToken(String username, String role, String userId) {
        return generateTokenInternal(username, role, userId, TOKEN_TYPE_REFRESH, REFRESH_EXPIRATION_SECONDS);
    }

    private String generateTokenInternal(String username,
                                         String role,
                                         String userId,
                                         String tokenType,
                                         long ttlSeconds) {
        long nowSeconds = Instant.now().getEpochSecond();
        long expSeconds = nowSeconds + ttlSeconds;

        Map<String, Object> header = Map.of(
                "alg", EXPECTED_JWT_ALG,
                "typ", EXPECTED_JWT_TYP
        );

        Map<String, Object> payload = new HashMap<>();
        payload.put("iss", ISSUER);
        payload.put("sub", username);
        payload.put("role", role);
        payload.put("userId", userId);
        payload.put("typ", tokenType);
        payload.put("jti", UUID.randomUUID().toString());
        payload.put("iat", nowSeconds);
        payload.put("exp", expSeconds);

        try {
            String encodedHeader = base64UrlEncode(objectMapper.writeValueAsString(header).getBytes(StandardCharsets.UTF_8));
            String encodedPayload = base64UrlEncode(objectMapper.writeValueAsString(payload).getBytes(StandardCharsets.UTF_8));
            String dataToSign = encodedHeader + "." + encodedPayload;
            String signature = sign(dataToSign);

            return dataToSign + "." + signature;
        } catch (Exception ex) {
            throw new RuntimeException("Error generating JWT token: " + ex.getMessage(), ex);
        }
    }

    /**
     * Validates an access token (typ=access), header algorithm, HMAC signature, expiration, and jti blocklist.
     */
    public Optional<UserAuthenticationClaims> parseAndValidate(String token) {
        return parseAndValidateInternal(token, TOKEN_TYPE_ACCESS);
    }

    /**
     * Strictly validates a refresh token (typ=refresh), header algorithm, HMAC signature, expiration, and jti blocklist.
     */
    public Optional<UserAuthenticationClaims> parseAndValidateRefreshToken(String token) {
        return parseAndValidateInternal(token, TOKEN_TYPE_REFRESH);
    }

    public void revokeToken(String bearerOrRawToken) {
        if (bearerOrRawToken == null || bearerOrRawToken.isBlank()) {
            return;
        }
        String raw = bearerOrRawToken.trim();
        if (raw.startsWith("Bearer ")) {
            raw = raw.substring(7).trim();
        }
        String[] parts = raw.split("\\.");
        if (parts.length != 3) {
            return;
        }
        try {
            String expectedSignature = sign(parts[0] + "." + parts[1]);
            if (!MessageDigest.isEqual(parts[2].getBytes(StandardCharsets.UTF_8),
                    expectedSignature.getBytes(StandardCharsets.UTF_8))) {
                return;
            }
            Map<String, Object> claims = parseJsonSegment(parts[1]);
            Number exp = (Number) claims.get("exp");
            long expEpoch = exp != null ? exp.longValue() : Instant.now().getEpochSecond() + accessTtlSeconds;
            String revocationKey = extractRevocationKey(claims, parts[2]);
            evictExpiredRevocationsIfNeeded();
            revokedTokensByJti.put(revocationKey, expEpoch);

            RevokedTokenRepository repo = revokedTokenRepositoryProvider != null
                    ? revokedTokenRepositoryProvider.getIfAvailable()
                    : null;
            if (repo != null) {
                try {
                    repo.save(new RevokedTokenEntity(
                            revocationKey,
                            Instant.ofEpochSecond(expEpoch),
                            Instant.now()));
                } catch (Exception dbEx) {
                    log.warn("[JWT] Failed to persist revoked token {} to database (kept in memory): {}",
                            revocationKey, dbEx.getMessage());
                }
            }
        } catch (Exception ex) {
            log.debug("[JWT] Ignoring unparseable token during logout revocation: {}", ex.getMessage());
        }
    }

    private Optional<UserAuthenticationClaims> parseAndValidateInternal(String token, String expectedType) {
        if (token == null || token.isBlank()) {
            return Optional.empty();
        }

        String[] parts = token.split("\\.");
        if (parts.length != 3) {
            return Optional.empty();
        }

        try {
            // 1. Explicitly validate JWT header (alg=HS256, typ=JWT)
            Map<String, Object> header = parseJsonSegment(parts[0]);
            Object algObj = header.get("alg");
            Object typHeaderObj = header.get("typ");
            if (algObj == null || !EXPECTED_JWT_ALG.equals(algObj.toString())) {
                log.warn("[JWT] Rejected token with unsupported algorithm header: {}", algObj);
                return Optional.empty();
            }
            if (typHeaderObj != null && !EXPECTED_JWT_TYP.equalsIgnoreCase(typHeaderObj.toString())) {
                log.warn("[JWT] Rejected token with invalid typ header: {}", typHeaderObj);
                return Optional.empty();
            }

            // 2. Verify HMAC-SHA256 signature in constant time
            String dataToSign = parts[0] + "." + parts[1];
            String expectedSignature = sign(dataToSign);
            if (!MessageDigest.isEqual(parts[2].getBytes(StandardCharsets.UTF_8),
                    expectedSignature.getBytes(StandardCharsets.UTF_8))) {
                log.warn("[JWT] Token signature is invalid!");
                return Optional.empty();
            }

            // 3. Validate expiration, issuer, and token type
            Map<String, Object> claims = parseJsonSegment(parts[1]);
            long nowSeconds = Instant.now().getEpochSecond();
            Number exp = (Number) claims.get("exp");
            if (exp == null || exp.longValue() < nowSeconds) {
                log.warn("[JWT] Token is invalid: missing 'exp' claim or token has expired (exp={})", exp);
                return Optional.empty();
            }

            Object issObj = claims.get("iss");
            if (issObj != null && !ISSUER.equals(issObj.toString())) {
                log.warn("[JWT] Token issuer mismatch: {}", issObj);
                return Optional.empty();
            }

            Object typObj = claims.get("typ");
            String tokenType = typObj != null ? typObj.toString() : null;
            if (tokenType == null || !expectedType.equalsIgnoreCase(tokenType)) {
                log.warn("[JWT] Token type mismatch: expected '{}' but got '{}'", expectedType, tokenType);
                return Optional.empty();
            }

            // 4. Check in-memory and persistent revocation blocklist
            String revocationKey = extractRevocationKey(claims, parts[2]);
            if (isRevoked(revocationKey, nowSeconds)) {
                log.warn("[JWT] Rejected revoked token (jti={})", revocationKey);
                return Optional.empty();
            }

            String username = (String) claims.get("sub");
            String role = (String) claims.get("role");
            String userId = (String) claims.get("userId");
            if (username == null || username.isBlank() || role == null || role.isBlank()) {
                log.warn("[JWT] Token is invalid: required claims 'sub' or 'role' are missing or empty");
                return Optional.empty();
            }
            return Optional.of(new UserAuthenticationClaims(username, role, userId));
        } catch (Exception ex) {
            log.error("[JWT] Error during token validation: {}", ex.getMessage());
            return Optional.empty();
        }
    }

    private boolean isRevoked(String revocationKey, long nowSeconds) {
        Long revokedExp = revokedTokensByJti.get(revocationKey);
        if (revokedExp != null && revokedExp >= nowSeconds) {
            return true;
        }
        RevokedTokenRepository repo = revokedTokenRepositoryProvider != null
                ? revokedTokenRepositoryProvider.getIfAvailable()
                : null;
        if (repo != null) {
            try {
                if (repo.existsByJtiAndExpiresAtAfter(revocationKey, Instant.ofEpochSecond(nowSeconds))) {
                    revokedTokensByJti.put(revocationKey, nowSeconds + accessTtlSeconds);
                    return true;
                }
            } catch (Exception dbEx) {
                log.debug("[JWT] Persistent revocation lookup skipped: {}", dbEx.getMessage());
            }
        }
        return false;
    }

    private String extractRevocationKey(Map<String, Object> claims, String signatureFallback) {
        Object jti = claims.get("jti");
        if (jti != null && !jti.toString().isBlank()) {
            return jti.toString();
        }
        return "sig:" + signatureFallback;
    }

    private void evictExpiredRevocationsIfNeeded() {
        long now = Instant.now().getEpochSecond();
        revokedTokensByJti.entrySet().removeIf(entry -> entry.getValue() < now);
        if (revokedTokensByJti.size() >= MAX_REVOKED_TOKENS) {
            int excess = revokedTokensByJti.size() - MAX_REVOKED_TOKENS + 1;
            var it = revokedTokensByJti.keySet().iterator();
            while (it.hasNext() && excess > 0) {
                it.next();
                it.remove();
                excess--;
            }
        }
    }

    public boolean validateToken(String token) {
        return parseAndValidate(token).isPresent();
    }

    public Map<String, Object> getClaims(String token) {
        if (!validateToken(token)) {
            throw new IllegalArgumentException("Invalid or expired JWT token");
        }
        String[] parts = token.split("\\.");
        return parseJsonSegment(parts[1]);
    }

    public String getUsername(String token) {
        return (String) getClaims(token).get("sub");
    }

    public String getRole(String token) {
        return (String) getClaims(token).get("role");
    }

    public String getUserId(String token) {
        return (String) getClaims(token).get("userId");
    }

    private String sign(String data) throws Exception {
        Mac mac = Mac.getInstance(HMAC_ALGO);
        SecretKeySpec keySpec = new SecretKeySpec(secretKeyBytes, HMAC_ALGO);
        mac.init(keySpec);
        byte[] rawHmac = mac.doFinal(data.getBytes(StandardCharsets.UTF_8));
        return base64UrlEncode(rawHmac);
    }

    private Map<String, Object> parseJsonSegment(String base64UrlSegment) {
        try {
            byte[] bytes = Base64.getUrlDecoder().decode(base64UrlSegment);
            return objectMapper.readValue(bytes, new TypeReference<>() {});
        } catch (Exception e) {
            throw new IllegalArgumentException("Invalid JWT JSON segment: " + e.getMessage());
        }
    }

    private String base64UrlEncode(byte[] data) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(data);
    }
}
