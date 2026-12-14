package ro.uaic.feaa.sdbis.supplychain.infrastructure.presentation.v1;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import ro.uaic.feaa.sdbis.supplychain.infrastructure.messaging.DlqRedriveService;
import ro.uaic.feaa.sdbis.supplychain.shared.DeadLetterMessageEntity;
import ro.uaic.feaa.sdbis.supplychain.shared.IDeadLetterParkingLotRepo;
import ro.uaic.feaa.sdbis.supplychain.shared.OutboxEventEntity;
import ro.uaic.feaa.sdbis.supplychain.shared.OutboxRepo;
import ro.uaic.feaa.sdbis.supplychain.shared.dto.DeadLetterMessageDTO;
import ro.uaic.feaa.sdbis.supplychain.shared.dto.OutboxMessageDTO;
import ro.uaic.feaa.sdbis.supplychain.shared.dto.PagedResponse;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Enterprise Canonical System Management REST Controller (V1).
 * Exposes DLQ (Dead-Letter Queue) and Transactional Outbox monitoring & retry endpoints.
 */
@RestController
@RequestMapping("/api/v1/system")
@Tag(name = "System V1", description = "Monitorizare DLQ si Transactional Outbox (REST Canonical V1)")
@PreAuthorize("hasRole('ADMIN')")
public class SystemV1Ctrl {

    private final IDeadLetterParkingLotRepo dlqRepo;
    private final OutboxRepo outboxRepo;
    private final DlqRedriveService dlqRedriveService;

    @Autowired
    public SystemV1Ctrl(IDeadLetterParkingLotRepo dlqRepo,
                        OutboxRepo outboxRepo,
                        DlqRedriveService dlqRedriveService) {
        this.dlqRepo = dlqRepo;
        this.outboxRepo = outboxRepo;
        this.dlqRedriveService = dlqRedriveService;
    }

    // ==========================================
    // DLQ Endpoints
    // ==========================================

    @GetMapping("/dlq")
    @Operation(summary = "Listeaza paginat mesajele din DLQ")
    public ResponseEntity<PagedResponse<DeadLetterMessageDTO>> listeazaDlq(
            @RequestParam(required = false, defaultValue = "true") boolean doarActive,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        int safePage = Math.max(0, page);
        int safeSize = Math.max(1, Math.min(size, 100));

        List<DeadLetterMessageEntity> entities = dlqRepo.findPaged(doarActive, safePage, safeSize);
        long total = dlqRepo.count(doarActive);

        List<DeadLetterMessageDTO> dtos = entities.stream()
                .map(DeadLetterMessageDTO::fromEntity)
                .toList();

        return ResponseEntity.ok(PagedResponse.of(dtos, safePage, safeSize, total));
    }

    @GetMapping("/dlq/{id}")
    @Operation(summary = "Obtine detaliile unui mesaj din DLQ")
    public ResponseEntity<DeadLetterMessageDTO> obtineDlq(@PathVariable UUID id) {
        return dlqRepo.gasesteDupaId(id)
                .map(DeadLetterMessageDTO::fromEntity)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @PostMapping("/dlq/{id}/retry")
    @Operation(summary = "Re-drive: republica mesajul DLQ in RabbitMQ si il marcheaza retried")
    public ResponseEntity<Map<String, String>> reincearcaDlq(@PathVariable UUID id) {
        dlqRedriveService.redrive(id);
        return ResponseEntity.ok(Map.of(
                "status", "RETRY_QUEUED",
                "message", "Mesajul DLQ a fost republicat in broker pentru re-procesare.",
                "id", id.toString()
        ));
    }

    // ==========================================
    // Outbox Endpoints (GAP-SYS-01)
    // ==========================================

    @GetMapping("/outbox")
    @Operation(summary = "Listeaza paginat mesajele din Transactional Outbox")
    public ResponseEntity<PagedResponse<OutboxMessageDTO>> listeazaOutbox(
            @RequestParam(required = false) Boolean published,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        int safePage = Math.max(0, page);
        int safeSize = Math.max(1, Math.min(size, 100));

        List<OutboxEventEntity> entities = outboxRepo.findOutboxEvents(published, safePage, safeSize);
        long total = outboxRepo.countOutboxEvents(published);

        List<OutboxMessageDTO> dtos = entities.stream()
                .map(OutboxMessageDTO::fromEntity)
                .toList();

        return ResponseEntity.ok(PagedResponse.of(dtos, safePage, safeSize, total));
    }

    @PostMapping("/outbox/{id}/retry")
    @Transactional
    @Operation(summary = "Re-marcheaza un eveniment din Outbox pentru re-publicare")
    public ResponseEntity<Map<String, String>> reincearcaOutbox(@PathVariable UUID id) {
        outboxRepo.resetForRetry(id);
        return ResponseEntity.ok(Map.of(
                "status", "RETRY_QUEUED",
                "message", "Evenimentul din Outbox a fost resetat pentru publicare.",
                "id", id.toString()
        ));
    }
}
