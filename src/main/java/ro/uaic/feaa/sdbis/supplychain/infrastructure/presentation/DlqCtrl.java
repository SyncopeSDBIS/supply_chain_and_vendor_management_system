package ro.uaic.feaa.sdbis.supplychain.infrastructure.presentation;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import ro.uaic.feaa.sdbis.supplychain.infrastructure.messaging.DlqRedriveService;
import ro.uaic.feaa.sdbis.supplychain.shared.DeadLetterMessageEntity;
import ro.uaic.feaa.sdbis.supplychain.shared.IDeadLetterParkingLotRepo;
import ro.uaic.feaa.sdbis.supplychain.shared.dto.DeadLetterMessageDTO;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping({ "/system/dlq", "/api/system/dlq" })
@Tag(name = "System DLQ", description = "Monitorizare si re-drive mesaje esuate din Dead-Letter Queue (AMQP)")
public class DlqCtrl {

    private final IDeadLetterParkingLotRepo dlqRepo;
    private final DlqRedriveService dlqRedriveService;

    @Autowired
    public DlqCtrl(IDeadLetterParkingLotRepo dlqRepo, DlqRedriveService dlqRedriveService) {
        this.dlqRepo = dlqRepo;
        this.dlqRedriveService = dlqRedriveService;
    }

    @GetMapping
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Listeaza mesajele esuate din DLQ (paginat)")
    public ResponseEntity<List<DeadLetterMessageDTO>> listeazaMesajeDlq(
            @RequestParam(required = false, defaultValue = "true") boolean doarActive,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size) {
        int safePage = Math.max(0, page);
        int safeSize = Math.max(1, Math.min(size, 100));
        List<DeadLetterMessageEntity> entities = dlqRepo.findPaged(doarActive, safePage, safeSize);
        List<DeadLetterMessageDTO> dtos = entities.stream()
                .map(DeadLetterMessageDTO::fromEntity)
                .toList();
        return ResponseEntity.ok(dtos);
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Obtine detaliile unui mesaj din DLQ")
    public ResponseEntity<DeadLetterMessageDTO> obtineMesajDlq(@PathVariable UUID id) {
        return dlqRepo.gasesteDupaId(id)
                .map(DeadLetterMessageDTO::fromEntity)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @PostMapping("/{id}/retry")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Re-drive: republica mesajul in RabbitMQ si il marcheaza retried")
    public ResponseEntity<Map<String, String>> reincearcaMesajDlq(@PathVariable UUID id) {
        dlqRedriveService.redrive(id);
        return ResponseEntity.ok(Map.of(
                "status", "RETRY_QUEUED",
                "message", "Mesajul a fost republicat in broker pentru re-procesare.",
                "id", id.toString()));
    }
}
