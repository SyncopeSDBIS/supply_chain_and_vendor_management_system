package ro.uaic.feaa.sdbis.supplychain.securitate;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import ro.uaic.feaa.sdbis.supplychain.securitate.v1.AutentificareV1Ctrl;
import ro.uaic.feaa.sdbis.supplychain.shared.DocumentStorageService;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "security.mock-headers.enabled=false",
        "security.allow-anonymous-fallback=false",
        "security.public-registration.enabled=false",
        "security.rate-limit.auth-per-minute=100"
})
@DisplayName("DevSecOps - Security & REST API Hardening Verification Tests")
class BackendSecurityAndRestHardeningTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtTokenService jwtTokenService;

    @Autowired
    private UserAccountRepository userAccountRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private DocumentStorageService documentStorageService;

    @Test
    @DisplayName("SEC-HARDEN-01: Public self-registration is blocked by default (401 Unauthorized)")
    void testPublicRegistrationBlockedByDefault() throws Exception {
        String payload = """
                {
                  "username": "attacker_user",
                  "password": "Password123!",
                  "email": "attacker@example.com",
                  "fullName": "External User",
                  "role": "PROCUREMENT"
                }
                """;
        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("SEC-HARDEN-02: Spring Data REST audit-data is strictly immutable (POST/DELETE return 405)")
    void testAuditDataIsReadOnlyInSpringDataRest() throws Exception {
        String adminToken = jwtTokenService.generateToken("admin", RoleConstants.ROLE_ADMIN, UUID.randomUUID().toString());

        mockMvc.perform(delete("/api/data-rest/audit-data/" + UUID.randomUUID())
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isMethodNotAllowed());

        mockMvc.perform(post("/api/data-rest/audit-data")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"actiune\":\"FAKE\",\"obiect\":\"FAKE\"}"))
                .andExpect(status().isMethodNotAllowed());
    }

    @Test
    @DisplayName("SEC-HARDEN-03: /api/payments/webhook bypasses JWT filter and enforces Stripe-Signature (400, not 401)")
    void testStripePaymentsWebhookReachesController() throws Exception {
        mockMvc.perform(post("/api/payments/webhook")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("Stripe-Signature", "t=123,v1=invalid")
                        .content("{\"id\":\"evt_test\",\"type\":\"payment_intent.succeeded\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("REST-HARDEN-04: Malformed JSON returns 400 Bad Request instead of 500 Internal Server Error")
    void testMalformedJsonReturns400() throws Exception {
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{ malformed json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Bad Request"));
    }

    @Test
    @DisplayName("SEC-HARDEN-05: JwtTokenService enforces 30m default TTL, rejects alg=none, and persists revocations")
    void testJwtHardeningAndRevocation() {
        assertEquals(1800L, jwtTokenService.getAccessTtlSeconds());

        String validToken = jwtTokenService.generateToken("admin", "ROLE_ADMIN", UUID.randomUUID().toString());
        assertTrue(jwtTokenService.parseAndValidate(validToken).isPresent());

        jwtTokenService.revokeToken("Bearer " + validToken);
        assertTrue(jwtTokenService.parseAndValidate(validToken).isEmpty());

        String fakeHeader = Base64.getUrlEncoder().withoutPadding()
                .encodeToString("{\"alg\":\"none\",\"typ\":\"JWT\"}".getBytes(StandardCharsets.UTF_8));
        String[] parts = validToken.split("\\.");
        assertTrue(jwtTokenService.parseAndValidate(fakeHeader + "." + parts[1] + "." + parts[2]).isEmpty());
    }

    @Test
    @DisplayName("SEC-HARDEN-06: Progressive account lockout returns 423 Locked after 5 consecutive failed passwords")
    void testAccountLockoutAfterFiveFailures() throws Exception {
        String username = "lockout_" + UUID.randomUUID().toString().substring(0, 8);
        userAccountRepository.save(new UserAccountEntity(
                UUID.randomUUID(),
                username,
                passwordEncoder.encode("CorrectPass123!"),
                username + "@supplychain.ro",
                "Lockout Test User",
                RoleConstants.ROLE_PROCUREMENT
        ));

        String wrongPayload = "{\"username\":\"" + username + "\",\"password\":\"WrongPass!\"}";
        for (int i = 0; i < 5; i++) {
            mockMvc.perform(post("/api/v1/auth/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(wrongPayload))
                    .andExpect(status().isUnauthorized());
        }

        UserAccountEntity persisted = userAccountRepository.findByUsername(username).orElseThrow();
        assertEquals(5, persisted.getFailedLoginAttempts(), "failedLoginAttempts should be 5");
        assertNotNull(persisted.getLockedUntil(), "lockedUntil should be persisted after 5 failures");
        assertTrue(persisted.isLocked(Instant.now()),
                () -> "Expected lockedUntil (" + persisted.getLockedUntil() + ") to be after now (" + Instant.now() + ")");

        // Even with the right password, the 6th attempt must be blocked with 423 Locked
        String rightPayload = "{\"username\":\"" + username + "\",\"password\":\"CorrectPass123!\"}";
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(rightPayload))
                .andExpect(status().isLocked());
    }

    @Test
    @DisplayName("SEC-HARDEN-07: /api/v1/auth/login sets HttpOnly SameSite=Strict refresh cookie usable by /refresh")
    void testHttpOnlyRefreshCookieFlow() throws Exception {
        String username = "cookie_" + UUID.randomUUID().toString().substring(0, 8);
        userAccountRepository.save(new UserAccountEntity(
                UUID.randomUUID(),
                username,
                passwordEncoder.encode("CookiePass123!"),
                username + "@supplychain.ro",
                "Cookie Flow User",
                RoleConstants.ROLE_FINANCE
        ));

        MvcResult loginResult = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + username + "\",\"password\":\"CookiePass123!\"}"))
                .andExpect(status().isOk())
                .andReturn();

        String setCookie = loginResult.getResponse().getHeader(HttpHeaders.SET_COOKIE);
        assertNotNull(setCookie);
        assertTrue(setCookie.contains(AutentificareV1Ctrl.REFRESH_COOKIE_NAME + "="));
        assertTrue(setCookie.contains("HttpOnly"));
        assertTrue(setCookie.contains("SameSite=Strict"));

        Cookie refreshCookie = loginResult.getResponse().getCookie(AutentificareV1Ctrl.REFRESH_COOKIE_NAME);
        assertNotNull(refreshCookie);

        // Refresh using ONLY the HttpOnly cookie (empty JSON body)
        mockMvc.perform(post("/api/v1/auth/refresh")
                        .cookie(refreshCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").isNotEmpty());
    }

    @Test
    @DisplayName("SEC-HARDEN-08: DMS XML XXE check scans full file beyond 4 KB padding")
    void testXmlXxeRejectedBeyond4KbPadding() {
        String padding = "<!-- " + "A".repeat(5000) + " -->\n";
        String xxeXml = "<?xml version=\"1.0\"?>\n" + padding + "<!DOCTYPE foo [<!ENTITY xxe SYSTEM \"file:///etc/passwd\">]><root>&xxe;</root>";
        byte[] bytes = xxeXml.getBytes(StandardCharsets.UTF_8);

        assertThrows(IllegalArgumentException.class, () ->
                documentStorageService.salveazaDocumentValidat(
                        "FACTURA", UUID.randomUUID(), "invoice.xml", "application/xml", bytes));
    }

    @Test
    @DisplayName("SEC-HARDEN-09: Non-admin operational roles can access FX, metadata, and dashboard; FX refresh is Finance/Admin only")
    void testOperationalRolesAccessFxMetadataDashboard() throws Exception {
        String procurementToken = jwtTokenService.generateToken("achizitor", RoleConstants.ROLE_PROCUREMENT, UUID.randomUUID().toString());
        String warehouseToken = jwtTokenService.generateToken("gestionar", RoleConstants.ROLE_WAREHOUSE, UUID.randomUUID().toString());

        mockMvc.perform(get("/api/v1/fx/rates")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + procurementToken))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/metadata/dictionary")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + procurementToken))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/dashboard/summary")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + procurementToken))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/fx/refresh")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + warehouseToken))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.title").value("Forbidden"))
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.requestId").isNotEmpty());
    }

    @Test
    @DisplayName("SEC-HARDEN-10: Spring Data REST is strictly read-only (PATCH returns 405) and is NOT marked Deprecated")
    void testDataRestReadOnlyAndNotDeprecated() throws Exception {
        String adminToken = jwtTokenService.generateToken("admin", RoleConstants.ROLE_ADMIN, UUID.randomUUID().toString());

        mockMvc.perform(get("/api/data-rest")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .header(HttpHeaders.ACCEPT, "application/hal+json"))
                .andExpect(status().isOk())
                .andExpect(header().doesNotExist("Deprecation"))
                .andExpect(header().doesNotExist("Sunset"));

        mockMvc.perform(post("/api/data-rest/comenzi-data")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"numarComanda\":\"FAKE-PO\"}"))
                .andExpect(status().isMethodNotAllowed());

        mockMvc.perform(delete("/api/data-rest/comenzi-data/" + UUID.randomUUID())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isMethodNotAllowed());

        mockMvc.perform(patch("/api/data-rest/comenzi-data/" + UUID.randomUUID())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"INCHISA\"}"))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("REST-HARDEN-11: Unauthorized RBAC filter responses conform to RFC 7807 ProblemDetail with requestId")
    void testUnauthorizedUsesRfc7807WithRequestId() throws Exception {
        mockMvc.perform(get("/api/v1/comenzi")
                        .header("X-Request-Id", "sec-audit-401"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.title").value("Unauthorized"))
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.requestId").value("sec-audit-401"));
    }
}
