package ro.uaic.feaa.sdbis.supplychain.infrastructure.presentation.v1;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import ro.uaic.feaa.sdbis.supplychain.shared.IJurnalAudit;
import ro.uaic.feaa.sdbis.supplychain.shared.dto.AuditLogEntryDTO;
import ro.uaic.feaa.sdbis.supplychain.shared.dto.PagedResponse;

import java.util.List;
import java.util.UUID;

/**
 * Enterprise Canonical Audit REST Controller (V1).
 * Strictly typed and canonical paginated responses for audit trails.
 */
@RestController
@RequestMapping("/api/v1/audit")
@Tag(name = "Audit V1", description = "Jurnal de audit securizat (REST Canonical V1)")
@PreAuthorize("hasAnyRole('ADMIN', 'PROCUREMENT', 'FINANCE', 'QUALITY')")
public class AuditV1Ctrl {

    private final IJurnalAudit auditService;

    public AuditV1Ctrl(IJurnalAudit auditService) {
        this.auditService = auditService;
    }

    @GetMapping
    @Operation(summary = "Interogheaza inregistrarile din jurnalul de audit cu paginare standard")
    public ResponseEntity<PagedResponse<AuditLogEntryDTO>> interogheazaAudit(
            @RequestParam(required = false) String referintaId,
            @RequestParam(required = false) String search,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size) {
        String filter = (referintaId != null && !referintaId.isBlank()) ? referintaId : search;
        int safePage = Math.max(0, page);
        int safeSize = Math.max(1, Math.min(size, 200));

        PageRequest pr = PageRequest.of(safePage, safeSize, Sort.by(Sort.Direction.DESC, "timestamp"));
        var pageResult = auditService.interogheazaAudit(filter, pr);

        List<AuditLogEntryDTO> dtos = pageResult.getContent().stream()
                .map(AuditLogEntryDTO::fromEntity)
                .toList();

        return ResponseEntity.ok(PagedResponse.of(dtos, safePage, safeSize, pageResult.getTotalElements()));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Obtine detaliile unei inregistrari de audit dupa ID")
    public ResponseEntity<AuditLogEntryDTO> obtineAuditEntry(@PathVariable UUID id) {
        return auditService.obtineAuditEntry(id)
                .map(AuditLogEntryDTO::fromEntity)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }
}
