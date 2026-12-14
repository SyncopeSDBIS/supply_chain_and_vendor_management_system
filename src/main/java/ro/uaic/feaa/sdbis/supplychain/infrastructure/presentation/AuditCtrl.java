package ro.uaic.feaa.sdbis.supplychain.infrastructure.presentation;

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
import ro.uaic.feaa.sdbis.supplychain.shared.AuditLogEntry;
import ro.uaic.feaa.sdbis.supplychain.shared.IJurnalAudit;
import ro.uaic.feaa.sdbis.supplychain.shared.dto.AuditLogEntryDTO;
import ro.uaic.feaa.sdbis.supplychain.shared.dto.PagedResponse;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping({"/audit", "/api/audit"})
@Tag(name = "Audit", description = "Consultare jurnal de audit securizat si imutabil (GDPR / NIS2)")
public class AuditCtrl {

    private final IJurnalAudit auditService;

    public AuditCtrl(IJurnalAudit auditService) {
        this.auditService = auditService;
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'PROCUREMENT', 'FINANCE', 'QUALITY')")
    @Operation(summary = "Interogheaza inregistrarile din jurnalul de audit (suporta paged=true pentru metadata)")
    public ResponseEntity<?> interogheazaAudit(
            @RequestParam(required = false) String referintaId,
            @RequestParam(required = false) String search,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size,
            @RequestParam(required = false, defaultValue = "false") boolean paged) {
        String filter = (referintaId != null && !referintaId.isBlank()) ? referintaId : search;
        PageRequest pr = PageRequest.of(Math.max(0, page), Math.max(1, size), Sort.by(Sort.Direction.DESC, "timestamp"));
        var pageResult = auditService.interogheazaAudit(filter, pr);
        List<AuditLogEntryDTO> dtos = pageResult.getContent().stream()
                .map(AuditLogEntryDTO::fromEntity)
                .toList();
        if (paged) {
            return ResponseEntity.ok(PagedResponse.of(dtos, page, size, pageResult.getTotalElements()));
        }
        return ResponseEntity.ok(dtos);
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'PROCUREMENT', 'FINANCE', 'QUALITY')")
    @Operation(summary = "Obtine detaliile unei inregistrari de audit dupa ID")
    public ResponseEntity<AuditLogEntryDTO> obtineAuditEntry(@PathVariable UUID id) {
        return auditService.obtineAuditEntry(id)
                .map(AuditLogEntryDTO::fromEntity)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }
}
