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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
    "security.mock-headers.enabled=true",
    "security.allow-anonymous-fallback=false"
})
@DisplayName("Method Security (@EnableMethodSecurity & @PreAuthorize) Tests (FIX SEC-CRIT-03)")
public class MethodSecurityEnforcementTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    @DisplayName("SEC-CRIT-03: Utilizator non-admin (ROLE_PROCUREMENT) primeste 403 Forbidden la apelarea /api/utilizatori")
    void testBuyerCannotAccessUsersList() throws Exception {
        mockMvc.perform(get("/api/utilizatori")
                        .header("X-User-Role", "ROLE_PROCUREMENT")
                        .header("X-User-Id", "buyer-test"))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("SEC-CRIT-03: Utilizator non-admin (ROLE_FINANCE) primeste 403 Forbidden la modificarea rolului")
    void testAccountantCannotUpdateRole() throws Exception {
        mockMvc.perform(put("/api/utilizatori/" + UUID.randomUUID() + "/rol")
                        .param("rol", "ROLE_ADMIN")
                        .header("X-User-Role", "ROLE_FINANCE")
                        .header("X-User-Id", "accountant-test"))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("SEC-CRIT-03: Administrator (ROLE_ADMIN) poate accesa lista de utilizatori conform @PreAuthorize")
    void testAdminCanAccessUsersList() throws Exception {
        mockMvc.perform(get("/api/utilizatori")
                        .header("X-User-Role", "ROLE_ADMIN")
                        .header("X-User-Id", "admin-test"))
                .andExpect(status().isOk());
    }
}
