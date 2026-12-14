package ro.uaic.feaa.sdbis.supplychain.comenzi.presentation;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import ro.uaic.feaa.sdbis.supplychain.comenzi.application.ComandaApplicationService;
import ro.uaic.feaa.sdbis.supplychain.comenzi.application.command.AnuleazaComandaCommand;
import ro.uaic.feaa.sdbis.supplychain.comenzi.application.command.ConfirmaComandaCommand;
import ro.uaic.feaa.sdbis.supplychain.comenzi.domain.RezultatCalitateLot;
import ro.uaic.feaa.sdbis.supplychain.comenzi.domain.policy.PoliticaAprobareComanda;
import ro.uaic.feaa.sdbis.supplychain.comenzi.application.security.IApprovalAuthorityService;
import ro.uaic.feaa.sdbis.supplychain.shared.IdComanda;
import ro.uaic.feaa.sdbis.supplychain.shared.IdLot;

import java.time.LocalDate;
import java.util.UUID;

/**
 * Dedicated REST-RPC Controller for workflow actions and order state transitions (Bonus 3).
 * Separa clar operatiile CRUD pe resurse de orchestrarile de business workflow.
 */
@Deprecated(since = "1.1.0", forRemoval = false)
@RestController
@Validated
@RequestMapping({"/workflows/comenzi", "/api/workflows/comenzi"})
@Tag(name = "Comenzi - Workflow RPC (Legacy)", description = "Fluxuri de comanda RPC (Legacy v0 API - Use /api/v1/comenzi/* instead)")
public class ComandaWorkflowRpcCtrl {

    private final ComandaApplicationService appService;
    private final IApprovalAuthorityService authorityService;

    public ComandaWorkflowRpcCtrl(ComandaApplicationService appService, IApprovalAuthorityService authorityService) {
        this.appService = appService;
        this.authorityService = authorityService;
    }

    @PostMapping("/{id}/aprobare")
    @PreAuthorize("hasAnyRole('ADMIN', 'PROCUREMENT', 'FINANCE')")
    @Operation(summary = "Workflow RPC: Aproba o comanda conform politicii de praguri valorice")
    public ResponseEntity<Void> aprobaComanda(@PathVariable UUID id) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated() || "anonymousUser".equals(authentication.getPrincipal())) {
            throw new SecurityException("Autentificare obligatorie prin token Bearer JWT pentru aprobarea comenzilor.");
        }

        UUID utilizatorId = authorityService.extrageUtilizatorId(authentication);
        PoliticaAprobareComanda.NivelAprobare nivel = authorityService.determinaNivelAprobare(authentication.getAuthorities());
        if (nivel == null) {
            throw new SecurityException("Utilizatorul nu detine roluri cu autoritate de aprobare in modulul comenzi.");
        }

        appService.valideazaSiAproba(IdComanda.of(id), utilizatorId, nivel);
        return ResponseEntity.ok().build();
    }

    @PostMapping("/{id}/confirmare")
    @PreAuthorize("hasAnyRole('ADMIN', 'PROCUREMENT')")
    @Operation(summary = "Workflow RPC: Inregistreaza confirmarea comenzii de catre furnizor cu data promisa")
    public ResponseEntity<Void> confirmaComanda(@PathVariable UUID id, @RequestParam String dataPromisa) {
        appService.confirmaComanda(new ConfirmaComandaCommand(IdComanda.of(id), LocalDate.parse(dataPromisa)));
        return ResponseEntity.ok().build();
    }

    @PostMapping("/{id}/refuz")
    @PreAuthorize("hasAnyRole('ADMIN', 'PROCUREMENT')")
    @Operation(summary = "Workflow RPC: Inregistreaza refuzul comenzii de catre furnizor")
    public ResponseEntity<Void> refuzaComanda(@PathVariable UUID id) {
        appService.refuzaComanda(IdComanda.of(id));
        return ResponseEntity.ok().build();
    }

    @PostMapping("/{id}/anulare")
    @PreAuthorize("hasAnyRole('ADMIN', 'PROCUREMENT', 'FINANCE')")
    @Operation(summary = "Workflow RPC: Anuleaza o comanda de aprovizionare")
    public ResponseEntity<Void> anuleazaComanda(@PathVariable UUID id, @RequestParam(required = false) String motiv) {
        appService.anuleazaComanda(new AnuleazaComandaCommand(IdComanda.of(id), motiv));
        return ResponseEntity.ok().build();
    }

    @PostMapping("/{id}/returnare-draft")
    @PreAuthorize("hasAnyRole('ADMIN', 'PROCUREMENT')")
    @Operation(summary = "Workflow RPC: Returneaza o comanda Aprobata in starea Solicitat pentru revizuire")
    public ResponseEntity<Void> returneazaLaDraft(@PathVariable UUID id,
            @RequestParam(required = false, defaultValue = "Revision requested before vendor dispatch") String motiv) {
        appService.returneazaLaDraft(IdComanda.of(id), motiv);
        return ResponseEntity.ok().build();
    }

    @PostMapping("/{id}/inchidere")
    @PreAuthorize("hasAnyRole('ADMIN', 'PROCUREMENT', 'WAREHOUSE')")
    @Operation(summary = "Workflow RPC: Inchide definitiv o comanda complet receptionata")
    public ResponseEntity<Void> inchideComanda(@PathVariable UUID id) {
        appService.inchideComanda(IdComanda.of(id));
        return ResponseEntity.ok().build();
    }

    @PostMapping("/{id}/loturi/{lotId}/carantina")
    @PreAuthorize("hasAnyRole('ADMIN', 'QUALITY')")
    @Operation(summary = "Workflow RPC: Plaseaza un lot receptionat in carantina de inspectie")
    public ResponseEntity<Void> carantinaLot(@PathVariable UUID id, @PathVariable UUID lotId) {
        appService.plaseazaLotInCarantina(IdComanda.of(id), IdLot.of(lotId));
        return ResponseEntity.ok().build();
    }

    @PostMapping("/{id}/loturi/{lotId}/verdict")
    @PreAuthorize("hasAnyRole('ADMIN', 'QUALITY')")
    @Operation(summary = "Workflow RPC: Aplica verdictul de calitate pe lot")
    public ResponseEntity<Void> aplicaVerdictInspectie(@PathVariable UUID id,
                                                      @PathVariable UUID lotId,
                                                      @RequestParam String rezultat) {
        RezultatCalitateLot res = RezultatCalitateLot.valueOf(rezultat);
        appService.aplicaVerdictInspectie(IdComanda.of(id), IdLot.of(lotId), res);
        return ResponseEntity.ok().build();
    }

    @PostMapping("/{id}/loturi/{lotId}/retur")
    @PreAuthorize("hasAnyRole('ADMIN', 'QUALITY', 'WAREHOUSE')")
    @Operation(summary = "Workflow RPC: Returneaza un lot respins catre furnizor")
    public ResponseEntity<Void> returneazaLot(@PathVariable UUID id, @PathVariable UUID lotId) {
        appService.returneazaLotFurnizorului(IdComanda.of(id), IdLot.of(lotId));
        return ResponseEntity.ok().build();
    }
}
