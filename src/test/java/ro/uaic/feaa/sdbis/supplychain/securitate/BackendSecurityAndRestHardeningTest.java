package ro.uaic.feaa.sdbis.supplychain.securitate;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "security.mock-headers.enabled=false",
        "security.allow-anonymous-fallback=false",
        "security.public-registration.enabled=false"
})
@DisplayName("DevSecOps - Security & REST API Hardening Verification Tests")
class BackendSecurityAndRestHardeningTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtTokenService jwtTokenService;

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

        // Revoking token immediately invalidates it
        jwtTokenService.revokeToken("Bearer " + validToken);
        assertTrue(jwtTokenService.parseAndValidate(validToken).isEmpty());

        // Token with alg=none header is rejected
        String fakeHeader = Base64.getUrlEncoder().withoutPadding()
                .encodeToString("{\"alg\":\"none\",\"typ\":\"JWT\"}".getBytes(StandardCharsets.UTF_8));
        String[] parts = validToken.split("\\.");
        assertTrue(jwtTokenService.parseAndValidate(fakeHeader + "." + parts[1] + "." + parts[2]).isEmpty());
    }
}
