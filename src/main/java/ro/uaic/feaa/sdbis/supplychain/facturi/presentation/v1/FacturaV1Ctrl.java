package ro.uaic.feaa.sdbis.supplychain.facturi.presentation.v1;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import ro.uaic.feaa.sdbis.supplychain.calitate.api.ICalitateModuleApi;
import ro.uaic.feaa.sdbis.supplychain.calitate.api.dto.FurnizorSummaryDTO;
import ro.uaic.feaa.sdbis.supplychain.comenzi.api.IComenziModuleApi;
import ro.uaic.feaa.sdbis.supplychain.comenzi.api.dto.ComandaSummaryDTO;
import ro.uaic.feaa.sdbis.supplychain.comenzi.api.dto.LinieComandaDTO;
import ro.uaic.feaa.sdbis.supplychain.facturi.application.FacturaApplicationService;
import ro.uaic.feaa.sdbis.supplychain.facturi.application.StripeWebhookProcessingService;
import ro.uaic.feaa.sdbis.supplychain.facturi.application.dto.WebhookResponseDTO;
import ro.uaic.feaa.sdbis.supplychain.facturi.application.command.*;
import ro.uaic.feaa.sdbis.supplychain.facturi.application.query.*;
import ro.uaic.feaa.sdbis.supplychain.facturi.domain.*;
import ro.uaic.feaa.sdbis.supplychain.facturi.presentation.*;
import ro.uaic.feaa.sdbis.supplychain.facturi.presentation.v1.dto.*;
import ro.uaic.feaa.sdbis.supplychain.shared.*;
import ro.uaic.feaa.sdbis.supplychain.shared.dto.BulkOperationResultDTO;
import ro.uaic.feaa.sdbis.supplychain.shared.dto.PagedResponse;
import ro.uaic.feaa.sdbis.supplychain.shared.util.ETagUtils;

import java.math.BigDecimal;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.*;

/**
 * Enterprise RESTful Controller v1 for Invoicing, 3-Way Matching & Payments (Richardson Level 2+).
 */
@RestController
@Validated
@RequestMapping("/api/v1/facturi")
@Tag(name = "Facturi v1", description = "REST API v1 pentru facturi fiscale, NIR, reconciliere 3-Way Matching si plati bancare")
public class FacturaV1Ctrl {

    private final FacturaApplicationService appService;
    private final FacturaQueryService queryService;
    private final FacturaRepo facturaRepo;
    private final NIRRepo nirRepo;
    private final OrdinPlataRepo ordinPlataRepo;
    private final StripeWebhookProcessingService webhookProcessingService;
    private final ICalitateModuleApi calitateApi;
    private final IComenziModuleApi comenziApi;

    @Autowired
    public FacturaV1Ctrl(FacturaApplicationService appService,
                         FacturaQueryService queryService,
                         FacturaRepo facturaRepo,
                         NIRRepo nirRepo,
                         OrdinPlataRepo ordinPlataRepo,
                         StripeWebhookProcessingService webhookProcessingService,
                         @Autowired(required = false) ICalitateModuleApi calitateApi,
                         @Autowired(required = false) IComenziModuleApi comenziApi) {
        this.appService = appService;
        this.queryService = queryService;
        this.facturaRepo = facturaRepo;
        this.nirRepo = nirRepo;
        this.ordinPlataRepo = ordinPlataRepo;
        this.webhookProcessingService = webhookProcessingService;
        this.calitateApi = calitateApi;
        this.comenziApi = comenziApi;
    }

    // ==========================================
    // 1. FACTURI FISCALE
    // ==========================================

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    @PreAuthorize("hasAnyRole('ADMIN', 'FINANCE')")
    @Operation(summary = "Inregistreaza o factura fiscala noua (201 Created)")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Factura inregistrata cu succes"),
            @ApiResponse(responseCode = "400", description = "Date invalide"),
            @ApiResponse(responseCode = "409", description = "Conflict serie/numar factura sau comanda inexistenta")
    })
    public ResponseEntity<FacturaInregistrataResponse> inregistreazaFactura(@Valid @RequestBody InregistreazaFacturaRequest req) {
        if (req.getSerie() == null || req.getNumar() == null || req.getDataEmitere() == null
                || req.getDataScadenta() == null || req.getComandaId() == null || req.getFurnizorId() == null) {
            throw new IllegalArgumentException("Parametrii obligatorii lipsesc pentru inregistrarea facturii");
        }

        LinieFactura linie = new LinieFactura(
                CodMaterial.of(req.getMaterialCod()),
                req.getCantitate(),
                req.getUnitate(),
                Suma.of(req.getPretUnitar(), req.getMoneda()),
                req.getCotaTva() != null && req.getCotaTva().compareTo(BigDecimal.ZERO) >= 0
                        ? req.getCotaTva()
                        : new BigDecimal("0.19")
        );

        UUID id = appService.inregistreazaFactura(new InregistreazaFacturaCommand(
                req.getSerie(), req.getNumar(), LocalDate.parse(req.getDataEmitere()), LocalDate.parse(req.getDataScadenta()),
                IdComanda.of(req.getComandaId()), IdFurnizor.of(req.getFurnizorId()),
                Collections.singletonList(linie), Currency.getInstance(req.getMoneda())
        ));

        URI location = URI.create("/api/v1/facturi/" + id);
        return ResponseEntity.created(location).body(new FacturaInregistrataResponse(id, "Inregistrata"));
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'FINANCE')")
    @Operation(summary = "Listeaza facturile furnizor paginat uniform")
    public ResponseEntity<PagedResponse<FacturaListItemView>> listeazaFacturi(
            @RequestParam(required = false) UUID furnizorId,
            @RequestParam(required = false) UUID comandaId,
            @RequestParam(required = false) String stare,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        int boundedSize = Math.min(Math.max(1, size), 100);
        return ResponseEntity.ok(queryService.listeazaFacturiPaged(furnizorId, comandaId, stare, Math.max(0, page), boundedSize));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'FINANCE')")
    @Operation(summary = "Obtine detaliile complete ale facturii cu header ETag")
    public ResponseEntity<FacturaDetaliiView> obtineDetaliiFactura(@PathVariable UUID id) {
        FacturaFurnizor f = facturaRepo.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Factura nu a fost gasita: " + id));
        FacturaDetaliiView view = queryService.obtineDetaliiFactura(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Factura nu a fost gasita: " + id));
        return ResponseEntity.ok()
                .eTag(ETagUtils.formatETag(f.getVersion()))
                .body(view);
    }

    @PatchMapping(value = "/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    @PreAuthorize("hasAnyRole('ADMIN', 'FINANCE')")
    @Operation(summary = "Actualizare partiala factura (data scadenta) cu verificare ETag (If-Match)")
    public ResponseEntity<FacturaDetaliiView> modificaFactura(
            @PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody ActualizareFacturaRequest req) {
        FacturaFurnizor f = facturaRepo.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Factura nu a fost gasita: " + id));
        ETagUtils.validateIfMatch(ifMatch, f.getVersion());

        appService.actualizeazaFactura(id, req.dataScadenta());
        FacturaFurnizor actualizata = facturaRepo.findById(id).orElse(f);
        FacturaDetaliiView view = queryService.obtineDetaliiFactura(id).orElse(null);

        return ResponseEntity.ok()
                .eTag(ETagUtils.formatETag(actualizata.getVersion()))
                .body(view);
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'FINANCE')")
    @Operation(summary = "Sterge o factura neachitata (204 No Content)")
    public ResponseEntity<Void> stergeFactura(
            @PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch) {
        FacturaFurnizor f = facturaRepo.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Factura nu a fost gasita: " + id));
        ETagUtils.validateIfMatch(ifMatch, f.getVersion());
        appService.stergeFactura(id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{id}/contestare")
    @PreAuthorize("hasAnyRole('ADMIN', 'PROCUREMENT', 'FINANCE')")
    @Operation(summary = "Contesta factura fiscala")
    public ResponseEntity<Void> contestaFactura(@PathVariable UUID id, @RequestParam String motiv) {
        appService.contestaFactura(id, motiv);
        return ResponseEntity.ok().build();
    }

    @PostMapping("/{id}/anulare")
    @PreAuthorize("hasAnyRole('ADMIN', 'FINANCE')")
    @Operation(summary = "Anuleaza o factura fiscala cu motiv specificat")
    public ResponseEntity<Void> anuleazaFactura(
            @PathVariable UUID id,
            @Valid @RequestBody AnulareFacturaRequest req) {
        appService.anuleazaFactura(id, req.motiv());
        return ResponseEntity.noContent().build();
    }

    // ==========================================
    // 2. RECONCILIERE 3-WAY MATCHING
    // ==========================================

    @PostMapping("/{id}/reconciliere")
    @PreAuthorize("hasAnyRole('ADMIN', 'FINANCE')")
    @Operation(summary = "Declanseaza procesul automat de reconciliere 3-Way Matching")
    public ResponseEntity<Void> declanseazaReconciliere(@PathVariable UUID id) {
        appService.reconcilieazaFactura(new ReconciliereCommand(id));
        return ResponseEntity.ok().build();
    }

    @GetMapping("/{id}/reconciliere")
    @PreAuthorize("hasAnyRole('ADMIN', 'FINANCE')")
    @Operation(summary = "Gap Analysis: Obtine raportul de reconciliere 3-Way Matching pentru factura")
    public ResponseEntity<RezultatReconciliereView> obtineRaportReconciliere(@PathVariable UUID id) {
        FacturaFurnizor f = facturaRepo.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Factura nu a fost gasita: " + id));
        List<NIR> nirs = f.getComandaId() != null ? nirRepo.findByComandaId(f.getComandaId()) : List.of();
        ComandaSummaryDTO comanda = (comenziApi != null && f.getComandaId() != null)
                ? comenziApi.obtineDetaliiComanda(f.getComandaId().getValue()).orElse(null)
                : null;

        BigDecimal totalComandat = BigDecimal.ZERO;
        if (comanda != null && comanda.linii() != null) {
            for (LinieComandaDTO linieCmd : comanda.linii()) {
                if (linieCmd.cantitate() != null && linieCmd.pretUnitar() != null) {
                    totalComandat = totalComandat.add(linieCmd.cantitate().multiply(linieCmd.pretUnitar()));
                }
            }
        }

        BigDecimal difPret = BigDecimal.ZERO;
        BigDecimal difCantitate = BigDecimal.ZERO;
        List<String> note = new ArrayList<>();

        for (LinieFactura lf : f.getLinii()) {
            BigDecimal cantNIRAgregata = BigDecimal.ZERO;
            for (NIR n : nirs) {
                if (n != null && n.getStareNIR() != StareNIR.Stornat) {
                    cantNIRAgregata = cantNIRAgregata.add(n.calculeazaCantitateReceptionata(lf.getMaterial()));
                }
            }
            BigDecimal deltaCant = lf.getCantitate().subtract(cantNIRAgregata).abs();
            if (deltaCant.compareTo(BigDecimal.ZERO) > 0) {
                difCantitate = difCantitate.add(deltaCant);
                note.add("Diferenta cantitate " + lf.getMaterial().getCod() + ": facturat=" + lf.getCantitate() + ", NIR=" + cantNIRAgregata);
            }

            if (comanda != null && comanda.linii() != null) {
                LinieComandaDTO ls = comanda.linii().stream()
                        .filter(l -> l.material() != null && l.material().equals(lf.getMaterial().getCod()))
                        .findFirst()
                        .orElse(null);
                if (ls == null) {
                    BigDecimal valLinie = lf.getPretUnitar().getValoare().multiply(lf.getCantitate());
                    difPret = difPret.add(valLinie);
                    note.add("Materialul " + lf.getMaterial().getCod() + " nu exista pe comanda");
                } else if (ls.pretUnitar() != null) {
                    BigDecimal deltaPretUnitar = lf.getPretUnitar().getValoare().subtract(ls.pretUnitar()).abs();
                    if (deltaPretUnitar.compareTo(BigDecimal.ZERO) > 0) {
                        difPret = difPret.add(deltaPretUnitar.multiply(lf.getCantitate()));
                        note.add("Diferenta pret " + lf.getMaterial().getCod() + ": facturat=" + lf.getPretUnitar().getValoare() + ", comanda=" + ls.pretUnitar());
                    }
                }
            }
        }

        if (nirs.isEmpty()) {
            note.add("Nu exista NIR-uri receptionate pentru comanda asociata");
        }
        boolean conform = (f.getStareFactura() == StareFactura.AprobataLaPlata || f.getStareFactura() == StareFactura.Platita)
                || (!nirs.isEmpty() && comanda != null && difPret.compareTo(BigDecimal.ZERO) == 0 && difCantitate.compareTo(BigDecimal.ZERO) == 0);
        String detalii = note.isEmpty()
                ? "Factura este conforma cu receptiile si comanda"
                : String.join("; ", note);

        return ResponseEntity.ok(new RezultatReconciliereView(
                f.getIdFactura(),
                f.getStareFactura().name(),
                f.getValoare().getValoareTotala(),
                totalComandat,
                difPret,
                difCantitate,
                conform,
                detalii
        ));
    }

    @PostMapping("/{id}/aprobare-plata")
    @PreAuthorize("hasAnyRole('ADMIN', 'FINANCE')")
    @Operation(summary = "Aproba factura pentru plata (Four-Eyes Principle)")
    public ResponseEntity<Void> aprobaFacturaLaPlata(@PathVariable UUID id) {
        appService.aprobaFacturaLaPlata(id);
        return ResponseEntity.ok().build();
    }

    @PostMapping("/{id}/respingere-plata")
    @PreAuthorize("hasAnyRole('ADMIN', 'FINANCE')")
    @Operation(summary = "Respinge factura de la plata")
    public ResponseEntity<Void> respingeFacturaLaPlata(@PathVariable UUID id, @RequestParam String motiv) {
        appService.respingeFacturaLaPlata(id, motiv);
        return ResponseEntity.ok().build();
    }

    // ==========================================
    // 3. CASHFLOW & MANAGEMENT PLATI
    // ==========================================

    @GetMapping("/cashflow-prognoza")
    @PreAuthorize("hasAnyRole('ADMIN', 'FINANCE')")
    @Operation(summary = "Gap Analysis: Prognoza cashflow pe orizontul de scadenta")
    public ResponseEntity<CashflowPrognozaView> obtinePrognozaCashflow(@RequestParam(defaultValue = "30") int zile) {
        int orizont = Math.max(1, Math.min(zile, 3650));
        List<FacturaListItemView> facturi = queryService.listeazaFacturi(null, null, StareFactura.AprobataLaPlata.name(), 0, 1000);
        LocalDate acum = LocalDate.now();

        BigDecimal s7 = BigDecimal.ZERO;
        BigDecimal s14 = BigDecimal.ZERO;
        BigDecimal s30 = BigDecimal.ZERO;
        BigDecimal s60 = BigDecimal.ZERO;
        BigDecimal peste60 = BigDecimal.ZERO;
        int numarFacturiInOrizont = 0;

        for (FacturaListItemView f : facturi) {
            long diff = f.dataScadenta() != null ? ChronoUnit.DAYS.between(acum, f.dataScadenta()) : 0;
            if (diff > orizont) {
                continue;
            }
            numarFacturiInOrizont++;
            BigDecimal val = f.restDePlata() != null
                    ? f.restDePlata()
                    : (f.valoareTotala() != null ? f.valoareTotala() : BigDecimal.ZERO);
            if (diff <= 7) {
                s7 = s7.add(val);
            } else if (diff <= 14) {
                s14 = s14.add(val);
            } else if (diff <= 30) {
                s30 = s30.add(val);
            } else if (diff <= 60) {
                s60 = s60.add(val);
            } else {
                peste60 = peste60.add(val);
            }
        }

        return ResponseEntity.ok(new CashflowPrognozaView(s7, s14, s30, s60, peste60, numarFacturiInOrizont));
    }

    @PostMapping("/furnizori/{furnizorId}/blocare-plati")
    @PreAuthorize("hasAnyRole('ADMIN', 'FINANCE')")
    @Operation(summary = "Gap Analysis: Blocheaza toate platile catre un furnizor aflat in litigiu")
    public ResponseEntity<Void> blocheazaPlatiFurnizor(
            @PathVariable UUID furnizorId,
            @Valid @RequestBody BlocarePlatiRequest req) {
        appService.blocheazaPlatiFurnizor(IdFurnizor.of(furnizorId));
        return ResponseEntity.noContent().build();
    }

    // ==========================================
    // 4. SUB-RESURSE: NOTE DE INTRARE RECEPTIE (NIR)
    // ==========================================

    @PostMapping(value = "/nir", consumes = MediaType.APPLICATION_JSON_VALUE)
    @PreAuthorize("hasAnyRole('ADMIN', 'PROCUREMENT', 'FINANCE', 'WAREHOUSE')")
    @Operation(summary = "Inregistreaza manual o Nota de Intrare-Receptie (NIR) (201 Created)")
    public ResponseEntity<NirCreatResponse> creeazaNIR(@Valid @RequestBody CreeazaNirRequest req) {
        String numarNir = (req.numarNIR() != null && !req.numarNIR().isBlank())
                ? req.numarNIR().trim()
                : "NIR-" + LocalDate.now().getYear() + "-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        LocalDate dataRec = req.dataReception() != null ? req.dataReception() : LocalDate.now();
        UUID eventId = req.eventSursaId() != null ? req.eventSursaId() : UUID.randomUUID();

        List<LinieNIR> linii = req.linii().stream().map(l -> new LinieNIR(
                IdLot.of(l.lotId() != null ? l.lotId() : UUID.randomUUID()),
                CodMaterial.of(l.materialCod()),
                l.cantitateReceptionata(),
                l.unitateMasura()
        )).toList();

        GenereazaNIRCommand cmd = new GenereazaNIRCommand(numarNir, IdComanda.of(req.comandaId()), eventId, dataRec, linii);
        UUID nirId = appService.inregistreazaNIRManual(cmd);
        URI location = URI.create("/api/v1/facturi/nir/" + nirId);
        return ResponseEntity.created(location).body(new NirCreatResponse(nirId, numarNir, "Inregistrat"));
    }

    @GetMapping("/nir")
    @PreAuthorize("hasAnyRole('ADMIN', 'PROCUREMENT', 'FINANCE', 'WAREHOUSE')")
    @Operation(summary = "Listeaza NIR-urile paginat")
    public ResponseEntity<PagedResponse<NIRListItemView>> listeazaNIR(
            @RequestParam(required = false) UUID comandaId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        int boundedSize = Math.min(Math.max(1, size), 100);
        return ResponseEntity.ok(queryService.listeazaNIRPaged(comandaId, Math.max(0, page), boundedSize));
    }

    @GetMapping("/nir/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'PROCUREMENT', 'FINANCE', 'WAREHOUSE')")
    @Operation(summary = "Obtine detaliile unui NIR")
    public ResponseEntity<NIRListItemView> obtineDetaliiNIR(@PathVariable UUID id) {
        return queryService.obtineDetaliiNIR(id)
                .map(ResponseEntity::ok)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "NIR-ul nu a fost gasit: " + id));
    }

    // ==========================================
    // 5. SUB-RESURSE: ORDINE DE PLATA
    // ==========================================

    @PostMapping(value = "/facturi/{id}/ordine-plata", consumes = MediaType.APPLICATION_JSON_VALUE)
    @PreAuthorize("hasAnyRole('ADMIN', 'FINANCE')")
    @Operation(summary = "Creeaza un ordin de plata pentru o factura aprobata (201 Created)")
    public ResponseEntity<OrdinPlataCreatResponse> creeazaOrdinPlata(
            @PathVariable UUID id,
            @Valid @RequestBody CreeazaOrdinPlataRequest req) {
        if (req.getSuma() == null || req.getSuma().compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Parametrii obligatorii lipsesc pentru crearea ordinului de plata");
        }

        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        UUID creatorId = null;
        if (auth != null && auth.isAuthenticated() && !"anonymousUser".equals(auth.getPrincipal())) {
            String name = auth.getName();
            if (name != null && !name.isBlank()) {
                try {
                    creatorId = UUID.fromString(name);
                } catch (IllegalArgumentException ignored) {
                    creatorId = UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.UTF_8));
                }
            }
        }
        if (creatorId == null) {
            creatorId = req.getCreatDe();
        }
        if (creatorId == null) {
            throw new IllegalArgumentException("Identitatea creatorului lipseste pentru crearea ordinului de plata");
        }

        UUID ordinId = appService.creeazaOrdinPlata(new CreeazaOrdinPlataCommand(id, Suma.of(req.getSuma(), req.getMoneda()), creatorId));
        URI location = URI.create("/api/v1/facturi/ordine-plata/" + ordinId);
        return ResponseEntity.created(location).body(new OrdinPlataCreatResponse(ordinId, id, "Creat"));
    }

    @GetMapping("/ordine-plata")
    @PreAuthorize("hasAnyRole('ADMIN', 'FINANCE')")
    @Operation(summary = "Listeaza ordinele de plata paginat")
    public ResponseEntity<PagedResponse<OrdinPlataListItemView>> listeazaOrdinePlata(
            @RequestParam(required = false) UUID facturaId,
            @RequestParam(required = false) String stare,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        int boundedSize = Math.min(Math.max(1, size), 100);
        return ResponseEntity.ok(queryService.listeazaOrdinePlataPaged(facturaId, stare, Math.max(0, page), boundedSize));
    }

    @GetMapping("/ordine-plata/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'FINANCE')")
    @Operation(summary = "Obtine detaliile unui ordin de plata")
    public ResponseEntity<OrdinPlataListItemView> obtineDetaliiOrdinPlata(@PathVariable UUID id) {
        return queryService.obtineDetaliiOrdinPlata(id)
                .map(ResponseEntity::ok)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Ordinul de plata nu a fost gasit: " + id));
    }

    @PostMapping("/ordine-plata/{id}/aprobare")
    @PreAuthorize("hasAnyRole('ADMIN', 'FINANCE')")
    @Operation(summary = "Aproba ordinul de plata (Four-Eyes Principle)")
    public ResponseEntity<Void> aprobaOrdinPlata(@PathVariable UUID id) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || "anonymousUser".equals(auth.getPrincipal())) {
            throw new SecurityException("Autentificare obligatorie prin token Bearer JWT pentru aprobarea ordinului de plata.");
        }
        String name = auth.getName();
        UUID callerId;
        try {
            callerId = UUID.fromString(name);
        } catch (IllegalArgumentException ignored) {
            callerId = UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.UTF_8));
        }
        appService.aprobaOrdin(id, callerId);
        return ResponseEntity.ok().build();
    }

    @PostMapping("/ordine-plata/{id}/transmitere")
    @PreAuthorize("hasAnyRole('ADMIN', 'FINANCE')")
    @Operation(summary = "Transmite ordinul de plata catre procesatorul bancar")
    public ResponseEntity<Void> transmiteOrdinPlata(
            @PathVariable UUID id,
            @RequestParam @NotBlank(message = "IBAN-ul beneficiar este obligatoriu")
            @Pattern(regexp = "^[A-Za-z]{2}[0-9]{2}[A-Za-z0-9]{11,30}$", message = "Format IBAN invalid") String iban) {
        appService.transmiteOrdin(new TransmiteOrdinCommand(id, iban.trim().toUpperCase(Locale.ROOT)));
        return ResponseEntity.ok().build();
    }

    @PostMapping(value = "/ordine-plata/bulk-transmitere", consumes = MediaType.APPLICATION_JSON_VALUE)
    @PreAuthorize("hasAnyRole('ADMIN', 'FINANCE')")
    @Operation(summary = "Gap Analysis: Transmite in masa ordinele de plata aprobate catre banca")
    public ResponseEntity<BulkOperationResultDTO> bulkTransmiteOrdinePlata(@Valid @RequestBody BulkTransmiterePlatiRequest req) {
        int succes = 0;
        int esec = 0;
        List<String> mesaje = new ArrayList<>();

        for (UUID id : req.ordineIds()) {
            try {
                OrdinPlata o = ordinPlataRepo.findById(id)
                        .orElseThrow(() -> new NoSuchElementException("Ordin de plata inexistent: " + id));
                FacturaFurnizor f = facturaRepo.findById(o.getFacturaId())
                        .orElseThrow(() -> new NoSuchElementException("Factura asociata inexistenta: " + o.getFacturaId()));
                String ibanFurnizor = (calitateApi != null && f.getFurnizorId() != null)
                        ? calitateApi.obtineDetaliiFurnizor(f.getFurnizorId().getValue())
                                .map(FurnizorSummaryDTO::iban)
                                .orElse(null)
                        : null;
                if (ibanFurnizor == null || ibanFurnizor.isBlank()) {
                    throw new IllegalStateException("Furnizorul "
                            + (f.getFurnizorId() != null ? f.getFurnizorId().getValue() : "necunoscut")
                            + " nu are un IBAN configurat pentru ordinul " + id);
                }
                appService.transmiteOrdin(new TransmiteOrdinCommand(id, ibanFurnizor));
                succes++;
                mesaje.add("Ordinul " + id + " a fost transmis bancii.");
            } catch (Exception e) {
                esec++;
                mesaje.add("Eroare transmitere ordin " + id + ": " + e.getMessage());
            }
        }
        BulkOperationResultDTO result = new BulkOperationResultDTO(req.ordineIds().size(), succes, esec, mesaje);
        return ResponseEntity.status(result.resolveHttpStatusCode()).body(result);
    }

    @PostMapping("/ordine-plata/webhook-banca")
    @Operation(summary = "Webhook asincron notificari bancare Stripe / procesator plati")
    public ResponseEntity<WebhookResponseDTO> webhookBanca(
            @RequestBody(required = false) String rawPayload,
            @RequestHeader(value = "Stripe-Signature", required = false) String sigHeader) {
        var result = webhookProcessingService.proceseazaWebhookBanca(sigHeader, rawPayload);
        return ResponseEntity.status(result.statusCode()).body(WebhookResponseDTO.fromResult(result));
    }
}
