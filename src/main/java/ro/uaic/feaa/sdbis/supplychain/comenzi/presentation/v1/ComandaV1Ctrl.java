package ro.uaic.feaa.sdbis.supplychain.comenzi.presentation.v1;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import ro.uaic.feaa.sdbis.supplychain.comenzi.application.ComandaApplicationService;
import ro.uaic.feaa.sdbis.supplychain.comenzi.application.ComandaCommandFactory;
import ro.uaic.feaa.sdbis.supplychain.comenzi.application.command.AnuleazaComandaCommand;
import ro.uaic.feaa.sdbis.supplychain.comenzi.application.command.ConfirmaComandaCommand;
import ro.uaic.feaa.sdbis.supplychain.comenzi.application.command.CreeazaComandaCommand;
import ro.uaic.feaa.sdbis.supplychain.comenzi.application.command.InregistreazaExpediereCommand;
import ro.uaic.feaa.sdbis.supplychain.comenzi.application.command.InregistreazaReceptieCommand;
import ro.uaic.feaa.sdbis.supplychain.comenzi.application.dto.*;
import ro.uaic.feaa.sdbis.supplychain.comenzi.application.query.ComandaDetaliiView;
import ro.uaic.feaa.sdbis.supplychain.comenzi.application.query.ComandaListItemView;
import ro.uaic.feaa.sdbis.supplychain.comenzi.application.query.ComandaQueryService;
import ro.uaic.feaa.sdbis.supplychain.comenzi.application.query.DashboardLivrariView;
import ro.uaic.feaa.sdbis.supplychain.comenzi.application.query.IndicatoriOTIFFurnizorView;
import ro.uaic.feaa.sdbis.supplychain.comenzi.application.query.TrasabilitateLotView;
import ro.uaic.feaa.sdbis.supplychain.comenzi.application.security.IApprovalAuthorityService;
import ro.uaic.feaa.sdbis.supplychain.comenzi.domain.*;
import ro.uaic.feaa.sdbis.supplychain.comenzi.domain.policy.PoliticaAprobareComanda.NivelAprobare;
import ro.uaic.feaa.sdbis.supplychain.comenzi.presentation.ComandaCreatedResponse;
import ro.uaic.feaa.sdbis.supplychain.comenzi.presentation.LotPlanificatResponse;
import ro.uaic.feaa.sdbis.supplychain.comenzi.presentation.v1.dto.BulkAprobareComenziRequest;
import ro.uaic.feaa.sdbis.supplychain.comenzi.presentation.v1.dto.ConfirmaComandaRequest;
import ro.uaic.feaa.sdbis.supplychain.comenzi.presentation.v1.dto.ModificareComandaRequest;
import ro.uaic.feaa.sdbis.supplychain.shared.*;
import ro.uaic.feaa.sdbis.supplychain.shared.dto.BulkOperationResultDTO;
import ro.uaic.feaa.sdbis.supplychain.shared.dto.PagedResponse;
import ro.uaic.feaa.sdbis.supplychain.shared.util.ETagUtils;

import java.math.BigDecimal;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Enterprise RESTful Controller v1 for Purchase Orders (Procure-to-Pay Monolith).
 * Conforms to Richardson Maturity Level 2+, RFC 7232 (ETags / If-Match), and RFC 9110 HTTP Semantics.
 */
@RestController
@Validated
@RequestMapping("/api/v1/comenzi")
@Tag(name = "Comenzi v1", description = "REST API v1 pentru managementul comenzilor de aprovizionare, receptii si trasabilitate")
public class ComandaV1Ctrl {

    private final ComandaApplicationService appService;
    private final ComandaQueryService queryService;
    private final ComandaRepo comandaRepo;
    private final IApprovalAuthorityService authorityService;

    public ComandaV1Ctrl(ComandaApplicationService appService,
                         ComandaQueryService queryService,
                         ComandaRepo comandaRepo,
                         @Autowired(required = false) IApprovalAuthorityService authorityService) {
        this.appService = appService;
        this.queryService = queryService;
        this.comandaRepo = comandaRepo;
        this.authorityService = authorityService;
    }

    // ==========================================
    // 1. COMENZI APROVIZIONARE
    // ==========================================

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    @PreAuthorize("hasAnyRole('ADMIN', 'PROCUREMENT')")
    @Operation(summary = "Creeaza o comanda de aprovizionare (201 Created)")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Comanda creata cu succes"),
            @ApiResponse(responseCode = "400", description = "Date invalide"),
            @ApiResponse(responseCode = "409", description = "Conflict numar comanda sau reguli de business")
    })
    public ResponseEntity<ComandaCreatedResponse> creeazaComanda(@Valid @RequestBody CreeazaComandaRequest req) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        UUID buyerId = null;
        if (auth != null && auth.isAuthenticated() && !"anonymousUser".equals(auth.getPrincipal())) {
            boolean isAdmin = auth.getAuthorities().stream().anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
            if (!isAdmin || req.getCumparatorId() == null) {
                String name = auth.getName();
                if (name != null && !name.isBlank()) {
                    try {
                        buyerId = UUID.fromString(name);
                    } catch (IllegalArgumentException ignored) {
                        buyerId = UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.UTF_8));
                    }
                }
            }
        }
        if (buyerId == null) {
            buyerId = req.getCumparatorId();
        }
        CreeazaComandaCommand cmd = ComandaCommandFactory.fromRequest(req, buyerId);
        IdComanda id = appService.creeazaComanda(cmd);
        URI location = URI.create("/api/v1/comenzi/" + id.getValue());
        return ResponseEntity.created(location).body(new ComandaCreatedResponse(id.getValue(), req.getNumarComanda(), "Solicitat"));
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'PROCUREMENT', 'FINANCE', 'WAREHOUSE')")
    @Operation(summary = "Listeaza comenzile de aprovizionare paginat uniform")
    public ResponseEntity<PagedResponse<ComandaListItemView>> listeazaComenzi(
            @RequestParam(required = false) UUID furnizorId,
            @RequestParam(required = false) String stare,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        int boundedSize = Math.min(Math.max(1, size), 100);
        return ResponseEntity.ok(queryService.listeazaComenziPaged(furnizorId, stare, Math.max(0, page), boundedSize));
    }

    @GetMapping("/{id:[0-9a-fA-F\\-]{36}}")
    @PreAuthorize("hasAnyRole('ADMIN', 'PROCUREMENT', 'FINANCE', 'WAREHOUSE')")
    @Operation(summary = "Obtine detaliile complete ale unei comenzi cu header ETag")
    public ResponseEntity<ComandaDetaliiView> obtineDetaliiComanda(@PathVariable UUID id) {
        ComandaAprovizionare c = comandaRepo.findById(IdComanda.of(id))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Comanda nu a fost gasita: " + id));
        ComandaDetaliiView view = queryService.obtineDetaliiComanda(IdComanda.of(id))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Comanda nu a fost gasita: " + id));
        return ResponseEntity.ok()
                .eTag(ETagUtils.formatETag(c.getVersion()))
                .body(view);
    }

    @PatchMapping(value = "/{id:[0-9a-fA-F\\-]{36}}", consumes = MediaType.APPLICATION_JSON_VALUE)
    @PreAuthorize("hasAnyRole('ADMIN', 'PROCUREMENT')")
    @Operation(summary = "Modifica partial o comanda (data livrare ceruta, depozit) cu ETag (If-Match)")
    public ResponseEntity<ComandaDetaliiView> modificaComanda(
            @PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody ModificareComandaRequest body) {
        ComandaAprovizionare c = comandaRepo.findById(IdComanda.of(id))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Comanda nu a fost gasita: " + id));
        ETagUtils.validateIfMatch(ifMatch, c.getVersion());

        appService.editeazaComanda(IdComanda.of(id), body.dataLivrareCeruta(), body.depozit());
        ComandaAprovizionare actualizata = comandaRepo.findById(IdComanda.of(id)).orElse(c);
        ComandaDetaliiView view = queryService.obtineDetaliiComanda(IdComanda.of(id)).orElse(null);

        return ResponseEntity.ok()
                .eTag(ETagUtils.formatETag(actualizata.getVersion()))
                .body(view);
    }

    @DeleteMapping("/{id:[0-9a-fA-F\\-]{36}}")
    @PreAuthorize("hasAnyRole('ADMIN', 'PROCUREMENT')")
    @Operation(summary = "Sterge o comanda in stare incipienta (204 No Content)")
    public ResponseEntity<Void> stergeComanda(
            @PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch) {
        ComandaAprovizionare c = comandaRepo.findById(IdComanda.of(id))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Comanda nu a fost gasita: " + id));
        ETagUtils.validateIfMatch(ifMatch, c.getVersion());
        appService.stergeComanda(IdComanda.of(id));
        return ResponseEntity.noContent().build();
    }

    // ==========================================
    // 2. SUB-RESURSE: LINII SI LOTURI
    // ==========================================

    @GetMapping("/{id}/linii")
    @PreAuthorize("hasAnyRole('ADMIN', 'PROCUREMENT', 'FINANCE', 'WAREHOUSE')")
    @Operation(summary = "Gap Analysis: Listeaza colectia de sub-resurse linii ale comenzii")
    public ResponseEntity<List<ComandaDetaliiView.LinieDetaliiItemView>> listeazaLiniiComanda(@PathVariable UUID id) {
        ComandaDetaliiView view = queryService.obtineDetaliiComanda(IdComanda.of(id))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Comanda nu a fost gasita: " + id));
        return ResponseEntity.ok(view.linii());
    }

    @DeleteMapping("/{id}/linii/{codMaterial}")
    @PreAuthorize("hasAnyRole('ADMIN', 'PROCUREMENT')")
    @Operation(summary = "Gap Analysis: Elimina o linie individuala dintr-o comanda inainte de confirmare")
    public ResponseEntity<Void> stergeLinieComanda(
            @PathVariable UUID id,
            @PathVariable String codMaterial) {
        appService.stergeLinieComanda(IdComanda.of(id), codMaterial);
        return ResponseEntity.noContent().build();
    }

    @PostMapping(value = "/{id}/loturi", consumes = MediaType.APPLICATION_JSON_VALUE)
    @PreAuthorize("hasAnyRole('ADMIN', 'PROCUREMENT')")
    @Operation(summary = "Planifica un lot pe comanda de aprovizionare (201 Created)")
    public ResponseEntity<LotPlanificatResponse> planificaLot(
            @PathVariable UUID id,
            @Valid @RequestBody PlanificaLotRequest req) {
        IdLot lotId = appService.planificaLot(
                IdComanda.of(id),
                req.codLot(),
                CodMaterial.of(req.materialCod()),
                Cantitate.of(req.cantitate(), req.unitate()),
                req.dataProductie(),
                req.dataExpirare()
        );
        URI location = URI.create("/api/v1/comenzi/" + id + "/loturi/" + lotId.getValue());
        return ResponseEntity.created(location).body(new LotPlanificatResponse(lotId.getValue(), req.codLot()));
    }

    @PostMapping("/{id}/loturi/{lotId}/carantina")
    @PreAuthorize("hasAnyRole('ADMIN', 'QUALITY')")
    @Operation(summary = "Plaseaza lotul in carantina")
    public ResponseEntity<Void> carantinaLot(@PathVariable UUID id, @PathVariable UUID lotId) {
        appService.plaseazaLotInCarantina(IdComanda.of(id), IdLot.of(lotId));
        return ResponseEntity.ok().build();
    }

    @PostMapping("/{id}/loturi/{lotId}/verdict")
    @PreAuthorize("hasAnyRole('ADMIN', 'QUALITY')")
    @Operation(summary = "Aplica verdictul de calitate rezultat in urma inspectiei AQL")
    public ResponseEntity<Void> aplicaVerdictInspectie(
            @PathVariable UUID id,
            @PathVariable UUID lotId,
            @RequestParam String rezultat) {
        RezultatCalitateLot res = RezultatCalitateLot.valueOf(rezultat);
        appService.aplicaVerdictInspectie(IdComanda.of(id), IdLot.of(lotId), res);
        return ResponseEntity.ok().build();
    }

    @PostMapping("/{id}/loturi/{lotId}/retur")
    @PreAuthorize("hasAnyRole('ADMIN', 'QUALITY', 'WAREHOUSE')")
    @Operation(summary = "Returneaza un lot respins catre furnizor")
    public ResponseEntity<Void> returneazaLot(@PathVariable UUID id, @PathVariable UUID lotId) {
        appService.returneazaLotFurnizorului(IdComanda.of(id), IdLot.of(lotId));
        return ResponseEntity.ok().build();
    }

    // ==========================================
    // 3. TRANZITII DE STARE (CONSOLIDATE RESTFUL)
    // ==========================================

    @PostMapping("/{id}/aprobare")
    @PreAuthorize("hasAnyRole('ADMIN', 'PROCUREMENT', 'FINANCE')")
    @Operation(summary = "Aproba comanda conform politicii de autoritate")
    public ResponseEntity<ComandaDetaliiView> aprobaComanda(@PathVariable UUID id) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (authorityService != null && auth != null && auth.isAuthenticated()) {
            UUID callerId = authorityService.extrageUtilizatorId(auth);
            NivelAprobare nivel = authorityService.determinaNivelAprobare(auth.getAuthorities());
            if (nivel == null) {
                throw new SecurityException("Utilizatorul nu detine roluri cu autoritate de aprobare in modulul comenzi.");
            }
            appService.valideazaSiAproba(IdComanda.of(id), callerId, nivel);
        } else {
            appService.valideazaSiAproba(IdComanda.of(id));
        }

        ComandaAprovizionare c = comandaRepo.findById(IdComanda.of(id)).orElseThrow();
        ComandaDetaliiView view = queryService.obtineDetaliiComanda(IdComanda.of(id)).orElse(null);
        return ResponseEntity.ok().eTag(ETagUtils.formatETag(c.getVersion())).body(view);
    }

    @PostMapping(value = "/{id}/confirmare", consumes = MediaType.APPLICATION_JSON_VALUE)
    @PreAuthorize("hasAnyRole('ADMIN', 'PROCUREMENT')")
    @Operation(summary = "Confirma comanda de catre furnizor")
    public ResponseEntity<ComandaDetaliiView> confirmaComanda(
            @PathVariable UUID id,
            @Valid @RequestBody ConfirmaComandaRequest req) {
        appService.confirmaComanda(new ConfirmaComandaCommand(IdComanda.of(id), req.dataPromisa()));
        ComandaAprovizionare c = comandaRepo.findById(IdComanda.of(id)).orElseThrow();
        ComandaDetaliiView view = queryService.obtineDetaliiComanda(IdComanda.of(id)).orElse(null);
        return ResponseEntity.ok().eTag(ETagUtils.formatETag(c.getVersion())).body(view);
    }

    @PostMapping("/{id}/refuz")
    @PreAuthorize("hasAnyRole('ADMIN', 'PROCUREMENT')")
    @Operation(summary = "Refuza comanda de catre furnizor")
    public ResponseEntity<Void> refuzaComanda(@PathVariable UUID id) {
        appService.refuzaComanda(IdComanda.of(id));
        return ResponseEntity.ok().build();
    }

    @PostMapping(value = "/{id}/expedieri", consumes = MediaType.APPLICATION_JSON_VALUE)
    @PreAuthorize("hasAnyRole('ADMIN', 'PROCUREMENT')")
    @Operation(summary = "Inregistreaza o expediere / transportator AWB")
    public ResponseEntity<Void> inregistreazaExpediere(
            @PathVariable UUID id,
            @Valid @RequestBody InregistreazaExpediereRequest req) {
        Set<IdLot> loturi = (req.loturiIds() != null)
                ? req.loturiIds().stream().map(IdLot::of).collect(Collectors.toSet())
                : Collections.emptySet();
        appService.inregistreazaExpediere(new InregistreazaExpediereCommand(IdComanda.of(id), req.transportator(), req.awb(), loturi));
        return ResponseEntity.ok().build();
    }

    @PostMapping(value = "/{id}/receptii", consumes = MediaType.APPLICATION_JSON_VALUE)
    @PreAuthorize("hasAnyRole('ADMIN', 'WAREHOUSE')")
    @Operation(summary = "Inregistreaza receptia marfii la depozit")
    public ResponseEntity<Void> inregistreazaReceptie(
            @PathVariable UUID id,
            @Valid @RequestBody InregistreazaReceptieRequest req) {
        appService.inregistreazaReceptie(new InregistreazaReceptieCommand(
                IdComanda.of(id),
                IdLot.of(req.lotId()),
                Cantitate.of(req.cantitate(), req.unitate())
        ));
        return ResponseEntity.ok().build();
    }

    @PostMapping("/{id}/anulare")
    @PreAuthorize("hasAnyRole('ADMIN', 'PROCUREMENT', 'FINANCE')")
    @Operation(summary = "Anuleaza comanda de aprovizionare")
    public ResponseEntity<Void> anuleazaComanda(@PathVariable UUID id, @RequestParam(required = false, defaultValue = "Anulata din interfata v1") String motiv) {
        appService.anuleazaComanda(new AnuleazaComandaCommand(IdComanda.of(id), motiv));
        return ResponseEntity.ok().build();
    }

    @PostMapping("/{id}/inchidere")
    @PreAuthorize("hasAnyRole('ADMIN', 'PROCUREMENT', 'WAREHOUSE')")
    @Operation(summary = "Inchide comanda dupa finalizarea integrala")
    public ResponseEntity<Void> inchideComanda(@PathVariable UUID id) {
        appService.inchideComanda(IdComanda.of(id));
        return ResponseEntity.ok().build();
    }

    @PostMapping("/{id}/estimare-livrare")
    @PreAuthorize("hasAnyRole('ADMIN', 'PROCUREMENT')")
    @Operation(summary = "Estimeaza data probabila de livrare conform istoricului")
    public ResponseEntity<Void> estimeazaDataLivrare(@PathVariable UUID id) {
        appService.estimeazaDataLivrare(IdComanda.of(id));
        return ResponseEntity.ok().build();
    }

    // ==========================================
    // 4. GAP ANALYSIS: BULK, EXPORT & METRICI
    // ==========================================

    @PostMapping(value = "/bulk-aprobare", consumes = MediaType.APPLICATION_JSON_VALUE)
    @PreAuthorize("hasAnyRole('ADMIN', 'PROCUREMENT', 'FINANCE')")
    @Operation(summary = "Gap Analysis: Aproba in lot comenzile sub plafonul de autoritate")
    public ResponseEntity<BulkOperationResultDTO> bulkAprobaComenzi(@Valid @RequestBody BulkAprobareComenziRequest req) {
        int succes = 0;
        int esec = 0;
        List<String> mesaje = new ArrayList<>();

        for (UUID id : req.comenziIds()) {
            try {
                appService.valideazaSiAproba(IdComanda.of(id));
                succes++;
                mesaje.add("Comanda " + id + " aprobata cu succes.");
            } catch (Exception e) {
                esec++;
                mesaje.add("Eroare aprobare comanda " + id + ": " + e.getMessage());
            }
        }
        BulkOperationResultDTO result = new BulkOperationResultDTO(req.comenziIds().size(), succes, esec, mesaje);
        return ResponseEntity.status(result.resolveHttpStatusCode()).body(result);
    }

    @GetMapping("/export")
    @PreAuthorize("hasAnyRole('ADMIN', 'PROCUREMENT', 'FINANCE')")
    @Operation(summary = "Gap Analysis: Exporta comenzile in format CSV")
    public ResponseEntity<String> exportaComenziCSV() {
        List<ComandaListItemView> comenzi = queryService.listeazaComenzi(null, null, 0, 1000);
        StringBuilder sb = new StringBuilder();
        sb.append("ID,NumarComanda,FurnizorId,CumparatorId,DataComanda,DataLivrareCeruta,Stare,ValoareTotalaEstimata\n");
        for (ComandaListItemView c : comenzi) {
            sb.append(sanitizeAndEscapeCsvCell(c.id())).append(",")
                    .append(sanitizeAndEscapeCsvCell(c.numarComanda())).append(",")
                    .append(sanitizeAndEscapeCsvCell(c.furnizorId())).append(",")
                    .append(sanitizeAndEscapeCsvCell(c.cumparatorId())).append(",")
                    .append(sanitizeAndEscapeCsvCell(c.dataComanda())).append(",")
                    .append(sanitizeAndEscapeCsvCell(c.dataLivrareCeruta())).append(",")
                    .append(sanitizeAndEscapeCsvCell(c.stareComanda())).append(",")
                    .append(sanitizeAndEscapeCsvCell(c.valoareTotalaEstimata() != null ? c.valoareTotalaEstimata() : BigDecimal.ZERO))
                    .append("\n");
        }

        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"comenzi_export.csv\"")
                .contentType(MediaType.parseMediaType("text/csv"))
                .body(sb.toString());
    }

    private String sanitizeAndEscapeCsvCell(Object value) {
        if (value == null) {
            return "\"\"";
        }
        String raw = value.toString();
        if (!raw.isEmpty()) {
            char first = raw.charAt(0);
            if (first == '=' || first == '+' || first == '-' || first == '@' || first == '\t' || first == '\r' || first == '\n') {
                raw = "'" + raw;
            }
        }
        return "\"" + raw.replace("\"", "\"\"") + "\"";
    }

    @GetMapping("/dashboard/livrari")
    @PreAuthorize("hasAnyRole('ADMIN', 'PROCUREMENT', 'FINANCE', 'WAREHOUSE')")
    @Operation(summary = "Dashboard livrari comenzi")
    public ResponseEntity<List<DashboardLivrariView>> obtineDashboardLivrari(@RequestParam(required = false) UUID furnizorId) {
        return ResponseEntity.ok(queryService.obtineDashboardLivrari(furnizorId));
    }

    @GetMapping("/loturi/{codLot}/trasabilitate")
    @PreAuthorize("hasAnyRole('ADMIN', 'PROCUREMENT', 'QUALITY', 'WAREHOUSE')")
    @Operation(summary = "Trasabilitate lot de marfa")
    public ResponseEntity<TrasabilitateLotView> obtineTrasabilitateLot(@PathVariable String codLot) {
        return queryService.obtineTrasabilitateLot(codLot)
                .map(ResponseEntity::ok)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Lotul nu a fost gasit: " + codLot));
    }

    @GetMapping("/furnizori/{furnizorId}/otif")
    @PreAuthorize("hasAnyRole('ADMIN', 'PROCUREMENT', 'FINANCE')")
    @Operation(summary = "Calculeaza indicatorii On-Time In-Full pentru un furnizor")
    public ResponseEntity<IndicatoriOTIFFurnizorView> calculeazaOTIF(
            @PathVariable UUID furnizorId,
            @RequestParam String deLa,
            @RequestParam String panaLa) {
        Perioada p = new Perioada(LocalDate.parse(deLa), LocalDate.parse(panaLa));
        return ResponseEntity.ok(queryService.calculeazaIndicatoriOTIF(IdFurnizor.of(furnizorId), p));
    }

    @GetMapping("/furnizori/{furnizorId}/performanta")
    @PreAuthorize("hasAnyRole('ADMIN', 'PROCUREMENT', 'FINANCE', 'WAREHOUSE')")
    @Operation(summary = "Obtine sumarul de performanta al furnizorului")
    public ResponseEntity<PerformantaLivrariSumarDTO> obtinePerformanta(
            @PathVariable UUID furnizorId,
            @RequestParam String deLa,
            @RequestParam String panaLa) {
        Perioada p = new Perioada(LocalDate.parse(deLa), LocalDate.parse(panaLa));
        return ResponseEntity.ok(appService.obtinePerformanta(IdFurnizor.of(furnizorId), p));
    }
}
