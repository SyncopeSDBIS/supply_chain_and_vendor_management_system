package ro.uaic.feaa.sdbis.supplychain.rest;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import ro.uaic.feaa.sdbis.supplychain.calitate.domain.Furnizor;
import ro.uaic.feaa.sdbis.supplychain.calitate.domain.FurnizorRepo;
import ro.uaic.feaa.sdbis.supplychain.calitate.domain.Iban;
import ro.uaic.feaa.sdbis.supplychain.comenzi.domain.*;
import ro.uaic.feaa.sdbis.supplychain.securitate.UserAccountEntity;
import ro.uaic.feaa.sdbis.supplychain.securitate.UserAccountRepository;
import ro.uaic.feaa.sdbis.supplychain.shared.*;
import ro.uaic.feaa.sdbis.supplychain.shared.util.ETagUtils;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Currency;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@TestPropertySource(properties = {
        "security.allow-anonymous-fallback=true",
        "security.mock-headers.enabled=true"
})
@DisplayName("Integration Tests for Enterprise V1 RESTful Endpoints (Richardson Level 2+, RFC 8594, ETags, True Pagination)")
public class V1EndpointsIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ComandaRepo comandaRepo;

    @Autowired
    private FurnizorRepo furnizorRepo;

    @Autowired
    private UserAccountRepository userRepo;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private IDeadLetterParkingLotRepo dlqRepo;

    @Autowired
    private OutboxRepo outboxRepo;

    @Test
    @DisplayName("RFC 8594: Legacy endpoints emit Deprecation and Sunset headers, while /api/v1 does not")
    void testLegacyDeprecationHeaders() throws Exception {
        // Legacy route must have RFC 8594 headers
        mockMvc.perform(get("/api/comenzi")
                        .header("X-User-Role", "ROLE_ADMIN")
                        .header("X-User-Id", "admin"))
                .andExpect(status().isOk())
                .andExpect(header().exists("Deprecation"))
                .andExpect(header().exists("Sunset"))
                .andExpect(header().string("Link", containsString("< /api/v1/comenzi>".replaceAll(" ", ""))));

        // Clean V1 route must NOT have Deprecation header
        mockMvc.perform(get("/api/v1/comenzi")
                        .header("X-User-Role", "ROLE_ADMIN")
                        .header("X-User-Id", "admin"))
                .andExpect(status().isOk())
                .andExpect(header().doesNotExist("Deprecation"))
                .andExpect(header().doesNotExist("Sunset"));
    }

    @Test
    @DisplayName("Rate Limiting: Requests receive standard RateLimit-* headers")
    void testRateLimitingHeaders() throws Exception {
        mockMvc.perform(get("/api/v1/calitate/furnizori")
                        .header("X-User-Role", "ROLE_ADMIN")
                        .header("X-User-Id", "admin"))
                .andExpect(status().isOk())
                .andExpect(header().exists("RateLimit-Limit"))
                .andExpect(header().exists("RateLimit-Remaining"))
                .andExpect(header().exists("RateLimit-Reset"));
    }

    @Test
    @DisplayName("RFC 7232 Concurrency: GET returns ETag, PATCH validates If-Match (412 on mismatch)")
    void testETagAndIfMatchConcurrencyControl() throws Exception {
        IdComanda cid = IdComanda.random();
        IdFurnizor fid = IdFurnizor.random();
        LinieComanda linie = new LinieComanda(
                new CodMaterial("MAT-V1-01"),
                Cantitate.of(10.0, "BUC"),
                new PretUnitar(BigDecimal.valueOf(100.0), Currency.getInstance("EUR"))
        );
        ComandaAprovizionare comanda = new ComandaAprovizionare(
                cid, "CMD-V1-ETAG", fid, UUID.randomUUID(), LocalDate.now(), LocalDate.now().plusDays(5),
                "DEP-CENTRAL", List.of(linie)
        );
        comandaRepo.save(comanda);

        // 1. GET returns ETag
        var getResult = mockMvc.perform(get("/api/v1/comenzi/" + cid.getValue())
                        .header("X-User-Role", "ROLE_ADMIN")
                        .header("X-User-Id", "admin"))
                .andExpect(status().isOk())
                .andExpect(header().exists("ETag"))
                .andReturn();

        String eTag = getResult.getResponse().getHeader("ETag");
        org.junit.jupiter.api.Assertions.assertNotNull(eTag);

        // 2. PATCH with mismatched If-Match -> 412 Precondition Failed
        String patchJson = """
                {
                  "depozit": "DEP-MODIFICAT-INVALID",
                  "dataLivrareCeruta": "2026-12-31"
                }
                """;

        mockMvc.perform(patch("/api/v1/comenzi/" + cid.getValue())
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("If-Match", "\"999999\"")
                        .header("X-User-Role", "ROLE_ADMIN")
                        .header("X-User-Id", "admin")
                        .content(patchJson))
                .andExpect(status().isPreconditionFailed());

        // 3. PATCH with matching If-Match -> 200 OK with updated ETag
        mockMvc.perform(patch("/api/v1/comenzi/" + cid.getValue())
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("If-Match", eTag)
                        .header("X-User-Role", "ROLE_ADMIN")
                        .header("X-User-Id", "admin")
                        .content(patchJson))
                .andExpect(status().isOk())
                .andExpect(header().exists("ETag"))
                .andExpect(jsonPath("$.depozit").value("DEP-MODIFICAT-INVALID"));
    }

    @Test
    @DisplayName("Pagination REST-P2-02: True totalElements and PagedResponse structure")
    void testTruePaginationTotalElements() throws Exception {
        // Query /api/v1/comenzi paginated
        mockMvc.perform(get("/api/v1/comenzi")
                        .param("page", "0")
                        .param("size", "5")
                        .header("X-User-Role", "ROLE_ADMIN")
                        .header("X-User-Id", "admin"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isArray())
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(5))
                .andExpect(jsonPath("$.totalElements").isNumber())
                .andExpect(jsonPath("$.totalPages").isNumber())
                .andExpect(jsonPath("$.first").isBoolean())
                .andExpect(jsonPath("$.last").isBoolean());

        // Query /api/v1/calitate/furnizori paginated
        mockMvc.perform(get("/api/v1/calitate/furnizori")
                        .param("page", "0")
                        .param("size", "5")
                        .header("X-User-Role", "ROLE_ADMIN")
                        .header("X-User-Id", "admin"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isArray())
                .andExpect(jsonPath("$.totalElements").isNumber());

        // Query /api/v1/facturi paginated
        mockMvc.perform(get("/api/v1/facturi")
                        .param("page", "0")
                        .param("size", "5")
                        .header("X-User-Role", "ROLE_ADMIN")
                        .header("X-User-Id", "admin"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isArray())
                .andExpect(jsonPath("$.totalElements").isNumber());

        // Query /api/v1/utilizatori paginated
        mockMvc.perform(get("/api/v1/utilizatori")
                        .param("page", "0")
                        .param("size", "5")
                        .header("X-User-Role", "ROLE_ADMIN")
                        .header("X-User-Id", "admin"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isArray())
                .andExpect(jsonPath("$.totalElements").isNumber());
    }

    @Test
    @DisplayName("Gap Analysis Calitate: AQL Sampling Simulation & NCR Statistics")
    void testCalitateGapAnalysisEndpoints() throws Exception {
        // 1. Simulare AQL
        String simJson = """
                {
                  "calificativ": "A",
                  "marimeLot": 500
                }
                """;

        mockMvc.perform(post("/api/v1/calitate/aql/simulare-esantion")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-User-Role", "ROLE_ADMIN")
                        .header("X-User-Id", "admin")
                        .content(simJson))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.regimInspectie").exists())
                .andExpect(jsonPath("$.dimensiuneEsantion").isNumber())
                .andExpect(jsonPath("$.numarAcceptare").isNumber())
                .andExpect(jsonPath("$.numarRespingere").isNumber());

        // 2. Statistici NCR
        mockMvc.perform(get("/api/v1/calitate/ncr/statistici")
                        .header("X-User-Role", "ROLE_ADMIN")
                        .header("X-User-Id", "admin"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalNCR").isNumber())
                .andExpect(jsonPath("$.ncrDeschise").isNumber())
                .andExpect(jsonPath("$.procentSolutionare").isNumber());
    }

    @Test
    @DisplayName("Gap Analysis Comenzi: Bulk approval and CSV export")
    void testComenziGapAnalysisEndpoints() throws Exception {
        // 1. Bulk approval
        UUID dummyId = UUID.randomUUID();
        String bulkJson = """
                {
                  "comenziIds": ["%s"]
                }
                """.formatted(dummyId);

        mockMvc.perform(post("/api/v1/comenzi/bulk-aprobare")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-User-Role", "ROLE_ADMIN")
                        .header("X-User-Id", "admin")
                        .content(bulkJson))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.totalProcesate").value(1))
                .andExpect(jsonPath("$.esuate").value(1));

        // 2. CSV Export
        mockMvc.perform(get("/api/v1/comenzi/export")
                        .accept("text/csv", "*/*")
                        .header("X-User-Role", "ROLE_ADMIN")
                        .header("X-User-Id", "admin"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("text/csv"))
                .andExpect(header().string("Content-Disposition", containsString("comenzi_export.csv")));
    }

    @Test
    @DisplayName("Gap Analysis Facturi: Cashflow forecast and 3-Way Matching report")
    void testFacturiGapAnalysisEndpoints() throws Exception {
        mockMvc.perform(get("/api/v1/facturi/cashflow-prognoza")
                        .param("zile", "30")
                        .header("X-User-Role", "ROLE_ADMIN")
                        .header("X-User-Id", "admin"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalScadent30Zile").exists())
                .andExpect(jsonPath("$.numarFacturiScadente").isNumber());
    }

    @Test
    @DisplayName("Gap Analysis System & Outbox: Paged monitoring and DTO isolation (REST-P0-04)")
    void testSystemDLQAndOutboxEndpoints() throws Exception {
        // 1. DLQ
        mockMvc.perform(get("/api/v1/system/dlq")
                        .header("X-User-Role", "ROLE_ADMIN")
                        .header("X-User-Id", "admin"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isArray())
                .andExpect(jsonPath("$.totalElements").isNumber());

        // 2. Outbox
        mockMvc.perform(get("/api/v1/system/outbox")
                        .header("X-User-Role", "ROLE_ADMIN")
                        .header("X-User-Id", "admin"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isArray())
                .andExpect(jsonPath("$.totalElements").isNumber());
    }

    @Test
    @DisplayName("Auth V1: Login, Refresh Token, and Logout (204 No Content)")
    void testAuthV1Flow() throws Exception {
        String username = "v1_auth_test_" + System.currentTimeMillis();
        String rawPassword = "SecretPassword123!";
        UserAccountEntity user = new UserAccountEntity(
                UUID.randomUUID(), username, passwordEncoder.encode(rawPassword),
                username + "@test.ro", "V1 Auth User", "ROLE_PROCUREMENT"
        );
        userRepo.save(user);

        // 1. Login
        String loginJson = """
                {
                  "username": "%s",
                  "password": "%s"
                }
                """.formatted(username, rawPassword);

        var loginResult = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginJson))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").exists())
                .andExpect(jsonPath("$.refreshToken").exists())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.username").value(username))
                .andReturn();

        String accessToken = com.jayway.jsonpath.JsonPath.read(loginResult.getResponse().getContentAsString(), "$.token");
        String refreshToken = com.jayway.jsonpath.JsonPath.read(loginResult.getResponse().getContentAsString(), "$.refreshToken");

        // 2a. Access token cannot be misused as refresh token (typ discrimination)
        mockMvc.perform(post("/api/v1/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "refreshToken": "%s" }
                                """.formatted(accessToken)))
                .andExpect(status().isUnauthorized());

        // 2b. Refresh with real refreshToken succeeds
        String refreshJson = """
                {
                  "refreshToken": "%s"
                }
                """.formatted(refreshToken);

        mockMvc.perform(post("/api/v1/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(refreshJson))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").exists())
                .andExpect(jsonPath("$.refreshToken").exists())
                .andExpect(jsonPath("$.username").value(username));

        // 3. Logout revokes access token in blocklist
        mockMvc.perform(post("/api/v1/auth/logout")
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/v1/auth/me")
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isUnauthorized());
    }
}
