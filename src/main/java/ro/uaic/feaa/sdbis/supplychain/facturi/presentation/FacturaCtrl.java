package ro.uaic.feaa.sdbis.supplychain.facturi.presentation;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import ro.uaic.feaa.sdbis.supplychain.facturi.application.FacturaApplicationService;
import ro.uaic.feaa.sdbis.supplychain.facturi.application.StripeWebhookProcessingService;
import ro.uaic.feaa.sdbis.supplychain.facturi.application.command.CreeazaOrdinPlataCommand;
import ro.uaic.feaa.sdbis.supplychain.facturi.application.command.InregistreazaFacturaCommand;
import ro.uaic.feaa.sdbis.supplychain.facturi.application.command.ReconciliereCommand;
import ro.uaic.feaa.sdbis.supplychain.facturi.application.command.TransmiteOrdinCommand;
import ro.uaic.feaa.sdbis.supplychain.facturi.application.dto.WebhookResponseDTO;
import ro.uaic.feaa.sdbis.supplychain.facturi.application.query.FacturaDetaliiView;
import ro.uaic.feaa.sdbis.supplychain.facturi.application.query.FacturaListItemView;
import ro.uaic.feaa.sdbis.supplychain.facturi.application.query.FacturaQueryService;
import ro.uaic.feaa.sdbis.supplychain.facturi.application.query.NIRListItemView;
import ro.uaic.feaa.sdbis.supplychain.facturi.application.query.OrdinPlataListItemView;
import ro.uaic.feaa.sdbis.supplychain.facturi.application.query.ScadentarFacturiView;
import ro.uaic.feaa.sdbis.supplychain.facturi.application.command.GenereazaNIRCommand;
import ro.uaic.feaa.sdbis.supplychain.facturi.domain.LinieFactura;
import ro.uaic.feaa.sdbis.supplychain.facturi.domain.LinieNIR;
import ro.uaic.feaa.sdbis.supplychain.facturi.domain.Suma;
import ro.uaic.feaa.sdbis.supplychain.shared.CodMaterial;
import ro.uaic.feaa.sdbis.supplychain.shared.IdComanda;
import ro.uaic.feaa.sdbis.supplychain.shared.IdFurnizor;
import ro.uaic.feaa.sdbis.supplychain.shared.IdLot;
import ro.uaic.feaa.sdbis.supplychain.shared.dto.PagedResponse;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.Collections;
import java.util.Currency;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.UUID;

/**
 * Legacy REST Controller for Invoicing and Payments (Strangler Facade).
 *
 * @deprecated Since 1.1.0 in favor of clean canonical RESTful endpoints in
 *             {@code ro.uaic.feaa.sdbis.supplychain.facturi.presentation.v1.FacturaV1Ctrl}.
 */
@Deprecated(since = "1.1.0", forRemoval = false)
@RestController
@Validated
@RequestMapping({ "", "/api" })
@Tag(name = "Facturi (Legacy)", description = "Management facturi furnizor, receptii NIR, reconciliere 3-Way Matching si plati (Legacy - a se folosi /api/v1/facturi)")
public class FacturaCtrl {

    private final FacturaApplicationService appService;
    private final FacturaQueryService queryService;
    private final StripeWebhookProcessingService webhookProcessingService;

    public FacturaCtrl(FacturaApplicationService appService,
            FacturaQueryService queryService,
            StripeWebhookProcessingService webhookProcessingService) {
        this.appService = appService;
        this.queryService = queryService;
        this.webhookProcessingService = webhookProcessingService;
    }

    @PostMapping(value = "/facturi", consumes = MediaType.APPLICATION_JSON_VALUE)
    @PreAuthorize("hasAnyRole('ADMIN', 'FINANCE')")
    @Operation(summary = "Inregistreaza o noua factura fiscala de furnizor (JSON payload)")
    public ResponseEntity<FacturaInregistrataResponse> inregistreazaFacturaJson(
            @Valid @RequestBody InregistreazaFacturaRequest req) {
        return processInregistreazaFactura(req);
    }

    @PostMapping(value = "/facturi")
    @PreAuthorize("hasAnyRole('ADMIN', 'FINANCE')")
    @Operation(summary = "Inregistreaza o noua factura fiscala de furnizor (Form / URL-encoded payload)")
    public ResponseEntity<FacturaInregistrataResponse> inregistreazaFacturaForm(
            @Valid @ModelAttribute InregistreazaFacturaRequest req) {
        return processInregistreazaFactura(req);
    }

    private ResponseEntity<FacturaInregistrataResponse> processInregistreazaFactura(InregistreazaFacturaRequest req) {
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
                        : new BigDecimal("0.19"));

        UUID id = appService.inregistreazaFactura(new InregistreazaFacturaCommand(
                req.getSerie(),
                req.getNumar(),
                LocalDate.parse(req.getDataEmitere()),
                LocalDate.parse(req.getDataScadenta()),
                IdComanda.of(req.getComandaId()),
                IdFurnizor.of(req.getFurnizorId()),
                Collections.singletonList(linie),
                Currency.getInstance(req.getMoneda())));

        return new ResponseEntity<>(new FacturaInregistrataResponse(id, "Inregistrata"), HttpStatus.CREATED);
    }

    @PostMapping("/facturi/{id}/contestare")
    @PreAuthorize("hasAnyRole('ADMIN', 'PROCUREMENT', 'FINANCE')")
    @Operation(summary = "Inregistreaza o contestatie asupra facturii")
    public ResponseEntity<Void> contestaFactura(@PathVariable UUID id, @RequestParam String motiv) {
        appService.contestaFactura(id, motiv);
        return ResponseEntity.ok().build();
    }

    @PostMapping("/facturi/{id}/rezolvare-contestatie")
    @PreAuthorize("hasAnyRole('ADMIN', 'FINANCE')")
    @Operation(summary = "Rezolva contestatia facturii si o retrimite la verificare 3-Way Match")
    public ResponseEntity<Void> rezolvaContestatieFactura(@PathVariable UUID id,
            @RequestParam(required = false, defaultValue = "Vendor dispute resolved") String motiv) {
        appService.rezolvaContestatieFactura(id, motiv);
        return ResponseEntity.ok().build();
    }

    @PostMapping("/facturi/{id}/aprobare-override")
    @PreAuthorize("hasAnyRole('ADMIN', 'FINANCE')")
    @Operation(summary = "Aproba o factura Blocata cu Variance Override auditat")
    public ResponseEntity<Void> aprobaFacturaCuOverride(@PathVariable UUID id, @RequestParam String motiv) {
        appService.aprobaFacturaCuOverride(id, motiv);
        return ResponseEntity.ok().build();
    }

    @PostMapping("/facturi/{id}/reconciliere")
    @PreAuthorize("hasAnyRole('ADMIN', 'FINANCE')")
    @Operation(summary = "Executa reconcilierea 3-Way Matching intre Factura, Comanda si NIR")
    public ResponseEntity<Map<String, String>> reconcilieazaFactura(@PathVariable UUID id) {
        appService.reconcilieazaFactura(new ReconciliereCommand(id));
        return ResponseEntity.ok(Map.of(
                "status", "SUCCESS",
                "message", "Reconcilierea a fost executata"));
    }

    @PostMapping("/nir/{id}/contabilizare")
    @PreAuthorize("hasAnyRole('ADMIN', 'FINANCE')")
    @Operation(summary = "Contabilizeaza receptia bunurilor din NIR")
    public ResponseEntity<Void> contabilizeazaNIR(@PathVariable UUID id) {
        appService.contabilizeazaNIR(id);
        return ResponseEntity.ok().build();
    }

    @PostMapping("/nir/{id}/stornare")
    @PreAuthorize("hasAnyRole('ADMIN', 'FINANCE', 'WAREHOUSE')")
    @Operation(summary = "Storneaza receptia bunurilor din NIR")
    public ResponseEntity<Void> storneazaNIR(@PathVariable UUID id, @RequestParam String motiv) {
        appService.storneazaNIR(id, motiv);
        return ResponseEntity.ok().build();
    }

    @PostMapping(value = "/facturi/{id}/ordine-plata", consumes = MediaType.APPLICATION_JSON_VALUE)
    @PreAuthorize("hasAnyRole('ADMIN', 'FINANCE')")
    @Operation(summary = "Creeaza un ordin de plata pentru o factura aprobata (JSON payload)")
    public ResponseEntity<OrdinPlataCreatResponse> creeazaOrdinPlataJson(
            @PathVariable UUID id,
            @Valid @RequestBody CreeazaOrdinPlataRequest req) {
        return processCreeazaOrdinPlata(id, req);
    }

    @PostMapping(value = "/facturi/{id}/ordine-plata")
    @PreAuthorize("hasAnyRole('ADMIN', 'FINANCE')")
    @Operation(summary = "Creeaza un ordin de plata pentru o factura aprobata (Form payload)")
    public ResponseEntity<OrdinPlataCreatResponse> creeazaOrdinPlataForm(
            @PathVariable UUID id,
            @Valid @ModelAttribute CreeazaOrdinPlataRequest req) {
        return processCreeazaOrdinPlata(id, req);
    }

    private ResponseEntity<OrdinPlataCreatResponse> processCreeazaOrdinPlata(UUID id, CreeazaOrdinPlataRequest req) {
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

        UUID ordinId = appService.creeazaOrdinPlata(
                new CreeazaOrdinPlataCommand(id, Suma.of(req.getSuma(), req.getMoneda()), creatorId));
        return new ResponseEntity<>(new OrdinPlataCreatResponse(ordinId, id, "Creat"), HttpStatus.CREATED);
    }

    @PostMapping("/ordine-plata/{id}/aprobare")
    @PreAuthorize("hasAnyRole('ADMIN', 'FINANCE')")
    @Operation(summary = "Aproba ordinul de plata folosind identitatea din contextul de securitate (FIX SEC-02)")
    public ResponseEntity<Void> aprobaOrdin(@PathVariable UUID id) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || "anonymousUser".equals(auth.getPrincipal())) {
            throw new SecurityException(
                    "Autentificare obligatorie prin token Bearer JWT pentru aprobarea ordinului de plata.");
        }
        String name = auth.getName();
        if (name == null || name.isBlank()) {
            throw new SecurityException(
                    "Identitatea aprobatorului este obligatorie pentru aprobarea ordinului de plata.");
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

    @PostMapping("/ordine-plata/{id}/transmitere")
    @PreAuthorize("hasAnyRole('ADMIN', 'FINANCE')")
    @Operation(summary = "Transmite ordinul de plata catre institutia bancara")
    public ResponseEntity<Void> transmiteOrdin(@PathVariable UUID id, @RequestParam String iban) {
        appService.transmiteOrdin(new TransmiteOrdinCommand(id, iban));
        return ResponseEntity.ok().build();
    }

    @PostMapping("/ordine-plata/{id}/anulare")
    @PreAuthorize("hasAnyRole('ADMIN', 'FINANCE')")
    @Operation(summary = "Anuleaza un ordin de plata neexecutat (Creat, InAprobare, Aprobat, RespinsDeBanca)")
    public ResponseEntity<Void> anuleazaOrdin(@PathVariable UUID id,
            @RequestParam(required = false, defaultValue = "Cancelled by treasury") String motiv) {
        appService.anuleazaOrdinPlata(id, motiv);
        return ResponseEntity.ok().build();
    }

    @PostMapping(value = { "/ordine-plata/webhook-banca", "/plati/webhook-banca" })
    @Operation(summary = "Proceseaza webhook-ul Stripe / institutie bancara pentru confirmarea platii (FIX REST-02)")
    public ResponseEntity<WebhookResponseDTO> webhookBanca(
            @RequestHeader(value = "Stripe-Signature", required = false) String sigHeader,
            @RequestBody(required = false) String payload) {
        var result = webhookProcessingService.proceseazaWebhookBanca(sigHeader, payload);
        return ResponseEntity.status(result.statusCode()).body(WebhookResponseDTO.fromResult(result));
    }

    @GetMapping("/facturi/scadente")
    @PreAuthorize("hasAnyRole('ADMIN', 'FINANCE')")
    @Operation(summary = "Obtine raportul scadentar al facturilor de plata")
    public ResponseEntity<List<ScadentarFacturiView>> obtineScadentar() {
        return ResponseEntity.ok(queryService.obtineScadentar());
    }

    @GetMapping(value = "/facturi", produces = { MediaType.APPLICATION_JSON_VALUE, MediaType.APPLICATION_XML_VALUE })
    @PreAuthorize("hasAnyRole('ADMIN', 'FINANCE')")
    @Operation(summary = "Listeaza facturile furnizorilor paginat (suporta paged=true pentru metadata)")
    public ResponseEntity<?> listeazaFacturi(
            @RequestParam(required = false) UUID furnizorId,
            @RequestParam(required = false) UUID comandaId,
            @RequestParam(required = false) String stare,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false, defaultValue = "false") boolean paged) {
        List<FacturaListItemView> items = queryService.listeazaFacturi(furnizorId, comandaId, stare, page, size);
        if (paged) {
            return ResponseEntity.ok(queryService.listeazaFacturiPaged(furnizorId, comandaId, stare, page, size));
        }
        return ResponseEntity.ok(items);
    }

    @GetMapping(value = "/facturi/{id}", produces = { MediaType.APPLICATION_JSON_VALUE,
            MediaType.APPLICATION_XML_VALUE })
    @PreAuthorize("hasAnyRole('ADMIN', 'FINANCE')")
    @Operation(summary = "Obtine detaliile complete ale unei facturi")
    public ResponseEntity<FacturaDetaliiView> obtineDetaliiFactura(@PathVariable UUID id) {
        FacturaDetaliiView view = queryService.obtineDetaliiFactura(id)
                .orElseThrow(() -> new NoSuchElementException("Factura nu a fost gasita: " + id));
        return ResponseEntity.ok(view);
    }

    @PostMapping(value = "/nir", consumes = MediaType.APPLICATION_JSON_VALUE)
    @PreAuthorize("hasAnyRole('ADMIN', 'PROCUREMENT', 'FINANCE', 'WAREHOUSE')")
    @Operation(summary = "Inregistreaza manual un NIR (Nota de Intrare-Receptie)")
    public ResponseEntity<NirCreatResponse> inregistreazaNIRManual(@Valid @RequestBody CreeazaNirRequest req) {
        List<LinieNIR> linii = req.linii() == null ? List.of() : req.linii().stream()
                .map(l -> new LinieNIR(
                        l.lotId() != null ? IdLot.of(l.lotId()) : IdLot.random(),
                        CodMaterial.of(l.materialCod()),
                        l.cantitateReceptionata(),
                        l.unitateMasura()))
                .toList();

        String numarNir = (req.numarNIR() != null && !req.numarNIR().isBlank())
                ? req.numarNIR().trim()
                : "NIR-" + java.time.LocalDate.now().getYear() + "-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();

        UUID nirId = appService.inregistreazaNIRManual(new GenereazaNIRCommand(
                numarNir,
                IdComanda.of(req.comandaId()),
                req.eventSursaId() != null ? req.eventSursaId() : UUID.randomUUID(),
                req.dataReception() != null ? req.dataReception() : java.time.LocalDate.now(),
                linii));

        return new ResponseEntity<>(new NirCreatResponse(nirId, numarNir, "Inregistrat"), HttpStatus.CREATED);
    }

    @GetMapping("/nir")
    @PreAuthorize("hasAnyRole('ADMIN', 'PROCUREMENT', 'FINANCE', 'WAREHOUSE')")
    @Operation(summary = "Listeaza notele de intrare-receptie NIR (suporta paged=true pentru metadata)")
    public ResponseEntity<?> listeazaNIR(
            @RequestParam(required = false) UUID comandaId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false, defaultValue = "false") boolean paged) {
        List<NIRListItemView> items = queryService.listeazaNIR(comandaId, page, size);
        if (paged) {
            return ResponseEntity.ok(queryService.listeazaNIRPaged(comandaId, page, size));
        }
        return ResponseEntity.ok(items);
    }

    @GetMapping("/nir/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'PROCUREMENT', 'FINANCE', 'WAREHOUSE')")
    @Operation(summary = "Obtine detaliile unui NIR")
    public ResponseEntity<NIRListItemView> obtineDetaliiNIR(@PathVariable UUID id) {
        return queryService.obtineDetaliiNIR(id)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @GetMapping("/ordine-plata")
    @PreAuthorize("hasAnyRole('ADMIN', 'FINANCE')")
    @Operation(summary = "Listeaza ordinele de plata (suporta paged=true pentru metadata)")
    public ResponseEntity<?> listeazaOrdinePlata(
            @RequestParam(required = false) UUID facturaId,
            @RequestParam(required = false) String stare,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false, defaultValue = "false") boolean paged) {
        List<OrdinPlataListItemView> items = queryService.listeazaOrdinePlata(facturaId, stare, page, size);
        if (paged) {
            return ResponseEntity.ok(queryService.listeazaOrdinePlataPaged(facturaId, stare, page, size));
        }
        return ResponseEntity.ok(items);
    }

    @GetMapping("/ordine-plata/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'FINANCE')")
    @Operation(summary = "Obtine detaliile unui ordin de plata")
    public ResponseEntity<OrdinPlataListItemView> obtineDetaliiOrdinPlata(@PathVariable UUID id) {
        return queryService.obtineDetaliiOrdinPlata(id)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }
}
