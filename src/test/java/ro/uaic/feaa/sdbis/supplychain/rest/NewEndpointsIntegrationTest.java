package ro.uaic.feaa.sdbis.supplychain.rest;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import ro.uaic.feaa.sdbis.supplychain.calitate.domain.Furnizor;
import ro.uaic.feaa.sdbis.supplychain.calitate.domain.FurnizorRepo;
import ro.uaic.feaa.sdbis.supplychain.calitate.domain.Iban;
import ro.uaic.feaa.sdbis.supplychain.securitate.UserAccountEntity;
import ro.uaic.feaa.sdbis.supplychain.securitate.UserAccountRepository;
import ro.uaic.feaa.sdbis.supplychain.shared.AuditLogEntry;
import ro.uaic.feaa.sdbis.supplychain.shared.AuditLogRepository;
import ro.uaic.feaa.sdbis.supplychain.shared.DeadLetterMessageEntity;
import ro.uaic.feaa.sdbis.supplychain.shared.DeadLetterParkingLotRepoJPA;
import ro.uaic.feaa.sdbis.supplychain.shared.DocumentAtasatEntity;
import ro.uaic.feaa.sdbis.supplychain.shared.DocumentStorageRepository;
import ro.uaic.feaa.sdbis.supplychain.shared.IdFurnizor;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@TestPropertySource(properties = {
    "security.allow-anonymous-fallback=true",
    "security.mock-headers.enabled=true"
})
@DisplayName("Integration Tests for Newly Exposed REST Endpoints (Phase 3, 5, 6)")
public class NewEndpointsIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private RabbitTemplate rabbitTemplate;

    @Autowired
    private AuditLogRepository auditRepo;

    @Autowired
    private UserAccountRepository userRepo;

    @Autowired
    private DeadLetterParkingLotRepoJPA dlqRepo;

    @Autowired
    private DocumentStorageRepository docRepo;

    @Autowired
    private FurnizorRepo furnizorRepo;

    @Test
    @DisplayName("GET /api/audit - listing and query filtering by reference")
    void testAuditEndpoints() throws Exception {
        UUID auditId = UUID.randomUUID();
        AuditLogEntry entry = new AuditLogEntry(auditId, Instant.now(), "TEST_ACTION", "Ref: REF-999 | Test details");
        auditRepo.save(entry);

        mockMvc.perform(get("/api/audit")
                .header("X-User-Role", "ROLE_ADMIN")
                .header("X-User-Id", "admin"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$").isArray());

        mockMvc.perform(get("/api/audit")
                .param("search", "REF-999")
                .param("paged", "true")
                .header("X-User-Role", "ROLE_ADMIN")
                .header("X-User-Id", "admin"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.content").isArray())
            .andExpect(jsonPath("$.totalElements").value(1));

        mockMvc.perform(get("/api/audit/" + auditId)
                .header("X-User-Role", "ROLE_ADMIN")
                .header("X-User-Id", "admin"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.actiune").value("TEST_ACTION"));
    }

    @Test
    @DisplayName("User Management: GET /api/utilizatori, PUT role, PUT status")
    void testUserManagementEndpoints() throws Exception {
        UUID userId = UUID.randomUUID();
        UserAccountEntity user = new UserAccountEntity(
                userId, "testuser_" + System.currentTimeMillis(), "hash123",
                "test_" + System.currentTimeMillis() + "@test.ro", "Test User", "ROLE_PROCUREMENT"
        );
        userRepo.save(user);

        mockMvc.perform(get("/api/utilizatori")
                .header("X-User-Role", "ROLE_ADMIN")
                .header("X-User-Id", "admin"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$").isArray());

        mockMvc.perform(get("/api/utilizatori/" + userId)
                .header("X-User-Role", "ROLE_ADMIN")
                .header("X-User-Id", "admin"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.fullName").value("Test User"));

        mockMvc.perform(put("/api/utilizatori/" + userId + "/rol")
                .param("rol", "ROLE_FINANCE")
                .header("X-User-Role", "ROLE_ADMIN")
                .header("X-User-Id", "admin"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.rol").value("ROLE_FINANCE"));

        mockMvc.perform(put("/api/utilizatori/" + userId + "/status")
                .param("activ", "false")
                .header("X-User-Role", "ROLE_ADMIN")
                .header("X-User-Id", "admin"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.activ").value(false));
    }

    @Test
    @DisplayName("DLQ: GET /api/system/dlq and POST retry")
    void testDlqEndpoints() throws Exception {
        UUID msgId = UUID.randomUUID();
        DeadLetterMessageEntity msg = new DeadLetterMessageEntity(
                msgId, "consumer-1", "p2p.events", "{\"payload\":\"test\"}", "Test error", Instant.now()
        );
        dlqRepo.salveazaMesajEsuat(msg);

        mockMvc.perform(get("/api/system/dlq")
                .header("X-User-Role", "ROLE_ADMIN")
                .header("X-User-Id", "admin"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$").isArray());

        mockMvc.perform(get("/api/system/dlq/" + msgId)
                .header("X-User-Role", "ROLE_ADMIN")
                .header("X-User-Id", "admin"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.consumerId").value("consumer-1"));

        mockMvc.perform(post("/api/system/dlq/" + msgId + "/retry")
                .header("X-User-Role", "ROLE_ADMIN")
                .header("X-User-Id", "admin"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("RETRY_QUEUED"));

        org.mockito.Mockito.verify(rabbitTemplate).send(
                org.mockito.ArgumentMatchers.eq("supplychain.events.exchange"),
                org.mockito.ArgumentMatchers.eq("p2p.events"),
                org.mockito.ArgumentMatchers.any(Message.class));
        org.junit.jupiter.api.Assertions.assertTrue(dlqRepo.gasesteDupaId(msgId).orElseThrow().isRetried(),
                "Mesajul DLQ trebuie marcat retried dupa republicarea cu succes in RabbitMQ");
    }

    @Test
    @DisplayName("DMS: DELETE /api/documente/{id}")
    void testDeleteDocument() throws Exception {
        UUID docId = UUID.randomUUID();
        DocumentAtasatEntity doc = new DocumentAtasatEntity(
                docId, "AVIZ", UUID.randomUUID(), "test.pdf", "application/pdf", new byte[]{1, 2, 3}
        );
        docRepo.save(doc);

        mockMvc.perform(delete("/api/documente/" + docId)
                .header("X-User-Role", "ROLE_ADMIN")
                .header("X-User-Id", "admin"))
            .andExpect(status().isNoContent());
    }

    @Test
    @DisplayName("Supplier Actions: POST /api/furnizori/{id}/blocare, suspendare, scorecards")
    void testSupplierActions() throws Exception {
        IdFurnizor fId = IdFurnizor.random();
        Furnizor f = new Furnizor(
                fId, "RO" + System.currentTimeMillis(), "Furnizor Test Remediere SRL",
                null, null, new Iban("RO98BTRL0000000000000099"), Set.of("CAT-1"), null
        );
        f.trimiteLaEvaluare();
        f.aproba();
        furnizorRepo.add(f);

        mockMvc.perform(post("/api/furnizori/" + fId.getValue() + "/suspendare")
                .param("motiv", "Audit calitate temporar")
                .header("X-User-Role", "ROLE_QUALITY")
                .header("X-User-Id", "qm"))
            .andExpect(status().isOk());

        mockMvc.perform(post("/api/furnizori/" + fId.getValue() + "/blocare")
                .param("motiv", "Neconformitati repetate")
                .header("X-User-Role", "ROLE_QUALITY")
                .header("X-User-Id", "qm"))
            .andExpect(status().isOk());

        mockMvc.perform(get("/api/furnizori/" + fId.getValue() + "/scorecards")
                .header("X-User-Role", "ROLE_QUALITY")
                .header("X-User-Id", "qm"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$").isArray());
    }

    @Test
    @DisplayName("POST /api/nir - Manual NIR creation")
    void testCreateNirManual() throws Exception {
        String json = """
            {
              "numar": "NIR-TEST-999",
              "dataReceptie": "2026-03-01",
              "gestionar": "Popescu Ion",
              "comandaId": "%s",
              "furnizorId": "%s",
              "linii": [
                {
                  "numarLinie": 1,
                  "materialCod": "TABLA-01",
                  "cantitateFacturata": 10.0,
                  "cantitateReceptionata": 10.0,
                  "unitateMasura": "BUC",
                  "pretUnitar": 100.0,
                  "pretTotal": 1000.0
                }
              ]
            }
            """.formatted(UUID.randomUUID(), UUID.randomUUID());

        mockMvc.perform(post("/api/nir")
                .contentType(MediaType.APPLICATION_JSON)
                .header("X-User-Role", "ROLE_FINANCE")
                .header("X-User-Id", "contabil")
                .content(json))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.id").exists())
            .andExpect(jsonPath("$.status").value("Inregistrat"));
    }
}
