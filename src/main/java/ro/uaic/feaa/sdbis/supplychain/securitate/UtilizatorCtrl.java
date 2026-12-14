package ro.uaic.feaa.sdbis.supplychain.securitate;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.NoSuchElementException;
import java.util.UUID;

@Deprecated(since = "1.1.0", forRemoval = false)
@RestController
@RequestMapping({ "/utilizatori", "/api/utilizatori" })
@Tag(name = "Utilizatori (Legacy)", description = "Management utilizatori (Legacy v0 API - Use /api/v1/utilizatori instead)")
public class UtilizatorCtrl {

    private final IUtilizatorService utilizatorService;

    public UtilizatorCtrl(IUtilizatorService utilizatorService) {
        this.utilizatorService = utilizatorService;
    }

    @GetMapping
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Listeaza toti utilizatorii")
    public ResponseEntity<List<UtilizatorDTO>> listeazaUtilizatori() {
        return ResponseEntity.ok(utilizatorService.listeazaUtilizatori());
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Obtine detaliile unui utilizator")
    public ResponseEntity<UtilizatorDTO> obtineUtilizator(@PathVariable UUID id) {
        return utilizatorService.obtineUtilizator(id)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @PutMapping("/{id}/rol")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Actualizeaza rolul unui utilizator")
    public ResponseEntity<UtilizatorDTO> actualizeazaRol(@PathVariable UUID id, @RequestParam String rol) {
        return ResponseEntity.ok(utilizatorService.actualizeazaRol(id, rol));
    }

    @PutMapping("/{id}/status")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Activeaza sau dezactiveaza un utilizator")
    public ResponseEntity<UtilizatorDTO> actualizeazaStatus(@PathVariable UUID id, @RequestParam boolean activ) {
        return ResponseEntity.ok(utilizatorService.actualizeazaStatus(id, activ));
    }
}
