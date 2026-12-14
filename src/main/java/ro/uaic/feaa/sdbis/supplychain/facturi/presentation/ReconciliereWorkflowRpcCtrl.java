package ro.uaic.feaa.sdbis.supplychain.facturi.presentation;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import ro.uaic.feaa.sdbis.supplychain.facturi.application.FacturaApplicationService;
import ro.uaic.feaa.sdbis.supplychain.facturi.application.command.ReconciliereCommand;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Dedicated REST-RPC Controller for 3-Way Matching reconciliation and payment
 * authorization workflows (Bonus 3).
 */
@RestController
@Validated
@RequestMapping({ "/workflows/facturi", "/api/workflows/facturi" })
@Tag(name = "Facturi - Workflow RPC", description = "Fluxuri financiare RPC (3-Way Matching, autorizare plata)")
public class ReconciliereWorkflowRpcCtrl {

    private final FacturaApplicationService appService;

    public ReconciliereWorkflowRpcCtrl(FacturaApplicationService appService) {
        this.appService = appService;
    }

    @PostMapping("/{id}/reconciliere-3way")
    @PreAuthorize("hasAnyRole('ADMIN', 'FINANCE')")
    @Operation(summary = "Workflow RPC: Executa reconcilierea 3-Way Matching intre Factura, Comanda si NIR")
    public ResponseEntity<Map<String, String>> reconcilieazaFactura(@PathVariable UUID id) {
        appService.reconcilieazaFactura(new ReconciliereCommand(id));
        Map<String, String> resp = new HashMap<>();
        resp.put("status", "SUCCESS");
        resp.put("message", "Reconcilierea 3-Way Matching a fost executata cu succes.");
        resp.put("facturaId", id.toString());
        return ResponseEntity.ok(resp);
    }

    @PostMapping("/{id}/autorizare-plata")
    @PreAuthorize("hasAnyRole('ADMIN', 'FINANCE')")
    @Operation(summary = "Workflow RPC: Aproba/autorizeaza ordinul de plata asociat")
    public ResponseEntity<Void> autorizeazaPlata(@PathVariable UUID id) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || "anonymousUser".equals(auth.getPrincipal())) {
            throw new SecurityException("Autentificare obligatorie prin token Bearer JWT pentru aprobarea platii.");
        }
        String name = auth.getName();
        if (name == null || name.isBlank()) {
            throw new SecurityException("Identitatea aprobatorului este obligatorie.");
        }
        UUID callerId;
        try {
            callerId = UUID.fromString(name);
        } catch (IllegalArgumentException ignored) {
            callerId = UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.UTF_8));
        }
        appService.aprobaOrdin(id, callerId);
        return ResponseEntity.ok().build();
    }
}
