package ro.uaic.feaa.sdbis.supplychain.infrastructure.presentation.v1;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.persistence.EntityManager;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import ro.uaic.feaa.sdbis.supplychain.infrastructure.metadata.MetadataDictionaryService;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

@RestController
@RequestMapping("/api/v1/metadata")
@Tag(name = "Metadata Dictionary v1", description = "Authoritative ERP domain status definitions, workflow pipelines, governance rules, and live state counts")
public class MetadataV1Ctrl {

    private final MetadataDictionaryService metadataDictionaryService;
    private final EntityManager entityManager;

    public MetadataV1Ctrl(MetadataDictionaryService metadataDictionaryService,
                          EntityManager entityManager) {
        this.metadataDictionaryService = metadataDictionaryService;
        this.entityManager = entityManager;
    }

    public record WorkflowsTelemetryResponse(
            String version,
            Instant generatedAt,
            List<MetadataDictionaryService.PipelineDefinition> pipelines,
            List<MetadataDictionaryService.GovernanceRule> governanceRules,
            Map<String, Map<String, Long>> liveCounts
    ) {}

    @GetMapping("/dictionary")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Returns authoritative English definitions, pipelines, and governance rules for all ERP domain statuses")
    public ResponseEntity<MetadataDictionaryService.DictionaryResponse> getDictionary() {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.maxAge(1, TimeUnit.HOURS).cachePublic())
                .body(metadataDictionaryService.getDictionary());
    }

    @GetMapping("/workflows")
    @PreAuthorize("isAuthenticated()")
    @Transactional(readOnly = true)
    @Operation(summary = "Returns live PostgreSQL record counts per workflow state alongside authoritative pipeline definitions")
    public ResponseEntity<WorkflowsTelemetryResponse> getWorkflowsWithLiveCounts() {
        MetadataDictionaryService.DictionaryResponse dict = metadataDictionaryService.getDictionary();

        Map<String, Map<String, Long>> liveCounts = new LinkedHashMap<>();
        liveCounts.put("purchase-orders", countByState("SELECT c.stareComanda, COUNT(c) FROM ComandaAprovizionare c GROUP BY c.stareComanda"));
        liveCounts.put("invoices", countByState("SELECT f.stareFactura, COUNT(f) FROM FacturaFurnizor f GROUP BY f.stareFactura"));
        liveCounts.put("nir", countByState("SELECT n.stareNIR, COUNT(n) FROM NIR n GROUP BY n.stareNIR"));
        liveCounts.put("payments", countByState("SELECT o.stareOrdin, COUNT(o) FROM OrdinPlata o GROUP BY o.stareOrdin"));
        liveCounts.put("ncr", countByState("SELECT r.stareNCR, COUNT(r) FROM RaportNeconformitate r GROUP BY r.stareNCR"));
        liveCounts.put("suppliers", countByState("SELECT s.stareFurnizor, COUNT(s) FROM Furnizor s GROUP BY s.stareFurnizor"));

        return ResponseEntity.ok(new WorkflowsTelemetryResponse(
                dict.version(),
                Instant.now(),
                dict.pipelines(),
                dict.governanceRules(),
                liveCounts
        ));
    }

    private Map<String, Long> countByState(String jpql) {
        Map<String, Long> counts = new LinkedHashMap<>();
        try {
            List<Object[]> rows = entityManager.createQuery(jpql, Object[].class).getResultList();
            for (Object[] row : rows) {
                if (row != null && row.length >= 2 && row[0] != null && row[1] != null) {
                    counts.put(String.valueOf(row[0]), ((Number) row[1]).longValue());
                }
            }
        } catch (Exception ignored) {
            // Keep partial telemetry resilient if any table is unavailable
        }
        return counts;
    }
}
