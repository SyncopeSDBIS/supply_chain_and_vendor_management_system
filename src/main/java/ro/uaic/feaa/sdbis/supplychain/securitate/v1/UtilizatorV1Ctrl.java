package ro.uaic.feaa.sdbis.supplychain.securitate.v1;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import ro.uaic.feaa.sdbis.supplychain.securitate.IUtilizatorService;
import ro.uaic.feaa.sdbis.supplychain.securitate.UtilizatorDTO;
import ro.uaic.feaa.sdbis.supplychain.shared.dto.PagedResponse;

import java.util.UUID;

/**
 * Enterprise Canonical User Management REST Controller (V1).
 * Strictly typed and paginated administrative user account management.
 */
@RestController
@RequestMapping("/api/v1/utilizatori")
@Tag(name = "Utilizatori V1", description = "User management (REST Canonical V1)")
@PreAuthorize("hasRole('ADMIN')")
public class UtilizatorV1Ctrl {

    public record UpdateUserRoleRequest(@NotBlank(message = "Role is required") String rol) {}

    public record UpdateUserStatusRequest(@NotNull(message = "Active flag is required") Boolean activ) {}

    private final IUtilizatorService utilizatorService;

    public UtilizatorV1Ctrl(IUtilizatorService utilizatorService) {
        this.utilizatorService = utilizatorService;
    }

    @GetMapping
    @Operation(summary = "List all system users (paginated)")
    public ResponseEntity<PagedResponse<UtilizatorDTO>> listeazaUtilizatori(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        int safePage = Math.max(0, page);
        int safeSize = Math.max(1, Math.min(size, 100));
        return ResponseEntity.ok(utilizatorService.listeazaUtilizatoriPaged(safePage, safeSize));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get user account details by ID")
    public ResponseEntity<UtilizatorDTO> obtineUtilizator(@PathVariable UUID id) {
        return utilizatorService.obtineUtilizator(id)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @PatchMapping("/{id}/rol")
    @Operation(summary = "Update user RBAC role via JSON request body (canonical REST)")
    public ResponseEntity<UtilizatorDTO> actualizeazaRolPatch(
            @PathVariable UUID id,
            @Valid @RequestBody UpdateUserRoleRequest request) {
        return ResponseEntity.ok(utilizatorService.actualizeazaRol(id, request.rol()));
    }

    @PatchMapping("/{id}/status")
    @Operation(summary = "Activate or deactivate a user account via JSON request body (canonical REST)")
    public ResponseEntity<UtilizatorDTO> actualizeazaStatusPatch(
            @PathVariable UUID id,
            @Valid @RequestBody UpdateUserStatusRequest request) {
        return ResponseEntity.ok(utilizatorService.actualizeazaStatus(id, request.activ()));
    }

    @PutMapping("/{id}/rol")
    @Operation(summary = "Update user RBAC role (legacy query-param compatibility; prefer PATCH with JSON body)")
    public ResponseEntity<UtilizatorDTO> actualizeazaRol(@PathVariable UUID id, @RequestParam String rol) {
        return ResponseEntity.ok(utilizatorService.actualizeazaRol(id, rol));
    }

    @PutMapping("/{id}/status")
    @Operation(summary = "Activate or deactivate a user account (legacy query-param compatibility; prefer PATCH with JSON body)")
    public ResponseEntity<UtilizatorDTO> actualizeazaStatus(@PathVariable UUID id, @RequestParam boolean activ) {
        return ResponseEntity.ok(utilizatorService.actualizeazaStatus(id, activ));
    }
}
