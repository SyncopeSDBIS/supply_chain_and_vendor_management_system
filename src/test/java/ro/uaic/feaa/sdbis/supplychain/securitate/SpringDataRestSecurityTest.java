package ro.uaic.feaa.sdbis.supplychain.securitate;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
    "security.mock-headers.enabled=false",
    "security.allow-anonymous-fallback=false"
})
@DisplayName("DevSecOps - Spring Data REST Protection Tests (FIX SEC-CRIT-02)")
public class SpringDataRestSecurityTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtTokenService jwtTokenService;

    @Test
    @DisplayName("SEC-CRIT-02: Endpoint-ul /comenzi-data nu este expus public fara autentificare")
    void testSpringDataRestNotPubliclyExposed() throws Exception {
        mockMvc.perform(get("/comenzi-data"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("SEC-CRIT-02: Endpoint-ul /api/comenzi-data nu este expus public fara autentificare")
    void testApiSpringDataRestNotPubliclyExposed() throws Exception {
        mockMvc.perform(get("/api/comenzi-data"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("SEC-CRIT-02: Radacina /api/data-rest nu este expusa public fara autentificare")
    void testDataRestRootRequiresAuthentication() throws Exception {
        mockMvc.perform(get("/api/data-rest"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("SEC-CRIT-02: Rolurile non-ADMIN primesc 403 Forbidden pe /api/data-rest")
    void testDataRestForbiddenForNonAdmin() throws Exception {
        String buyerToken = jwtTokenService.generateToken("buyer", RoleConstants.ROLE_PROCUREMENT, UUID.randomUUID().toString());
        mockMvc.perform(get("/api/data-rest")
                        .header("Authorization", "Bearer " + buyerToken))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("HATEOAS: ROLE_ADMIN poate descoperi radacina /api/data-rest si colectia comenzi-data")
    void testDataRestAccessibleForAdmin() throws Exception {
        String adminToken = jwtTokenService.generateToken("admin", RoleConstants.ROLE_ADMIN, UUID.randomUUID().toString());
        mockMvc.perform(get("/api/data-rest")
                        .header("Authorization", "Bearer " + adminToken)
                        .header("Accept", "application/hal+json"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$._links.comenzi-data.href").exists())
                .andExpect(jsonPath("$._links.profile.href").exists());

        mockMvc.perform(get("/api/data-rest/comenzi-data")
                        .header("Authorization", "Bearer " + adminToken)
                        .header("Accept", "application/hal+json"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$._links.self.href").exists());
    }
}
