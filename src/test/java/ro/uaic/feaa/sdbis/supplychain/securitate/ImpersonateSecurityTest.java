package ro.uaic.feaa.sdbis.supplychain.securitate;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
    "security.seed-default-users=true",
    "security.mock-headers.enabled=false",
    "security.allow-anonymous-fallback=false"
})
@DisplayName("DevSecOps - Impersonate Endpoint Security Tests (FIX SEC-CRIT-01)")
public class ImpersonateSecurityTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    @DisplayName("SEC-CRIT-01: Apel anonim pe /api/auth/impersonate este respins cu 401 Unauthorized")
    void testAnonymousCannotImpersonate() throws Exception {
        ImpersonateRequest req = new ImpersonateRequest("ROLE_ADMIN");

        mockMvc.perform(post("/api/auth/impersonate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("SEC-CRIT-01: Utilizator non-admin (ROLE_PROCUREMENT) primeste 403 Forbidden la impersonare")
    void testNonAdminCannotImpersonate() throws Exception {
        // 1. Login ca achizitor (ROLE_PROCUREMENT)
        AuthLoginRequest loginReq = new AuthLoginRequest("achizitor", "achizitor123");
        MvcResult loginResult = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(loginReq)))
                .andExpect(status().isOk())
                .andReturn();

        String token = objectMapper.readTree(loginResult.getResponse().getContentAsString()).get("token").asText();
        assertNotNull(token);

        // 2. Incercare de impersonare in ROLE_ADMIN -> 403 Forbidden
        ImpersonateRequest req = new ImpersonateRequest("ROLE_ADMIN");
        mockMvc.perform(post("/api/auth/impersonate")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("SEC-CRIT-01: Administrator autentificat (ROLE_ADMIN) poate efectua impersonare cu succes")
    void testAdminCanImpersonate() throws Exception {
        // 1. Login ca admin
        AuthLoginRequest loginReq = new AuthLoginRequest("admin", "admin123");
        MvcResult loginResult = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(loginReq)))
                .andExpect(status().isOk())
                .andReturn();

        String adminToken = objectMapper.readTree(loginResult.getResponse().getContentAsString()).get("token").asText();
        assertNotNull(adminToken);

        // 2. Impersonare in ROLE_FINANCE
        ImpersonateRequest req = new ImpersonateRequest("ROLE_FINANCE");
        MvcResult impResult = mockMvc.perform(post("/api/auth/impersonate")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("ROLE_FINANCE"))
                .andExpect(jsonPath("$.token").isNotEmpty())
                .andReturn();

        String newRole = objectMapper.readTree(impResult.getResponse().getContentAsString()).get("role").asText();
        assertEquals("ROLE_FINANCE", newRole);
    }
}
