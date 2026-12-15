package ro.uaic.feaa.sdbis.supplychain.calitate.presentation.v1;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import ro.uaic.feaa.sdbis.supplychain.calitate.application.CalitateApplicationService;
import ro.uaic.feaa.sdbis.supplychain.calitate.application.command.AlocaInspectorCommand;
import ro.uaic.feaa.sdbis.supplychain.calitate.application.command.CalculScorecardCommand;
import ro.uaic.feaa.sdbis.supplychain.calitate.application.command.IncepeInspectieCommand;
import ro.uaic.feaa.sdbis.supplychain.calitate.application.command.InregistreazaVerdictCommand;
import ro.uaic.feaa.sdbis.supplychain.calitate.application.dto.ScorecardLunarDTO;
import ro.uaic.feaa.sdbis.supplychain.calitate.application.query.CalitateQueryService;
import ro.uaic.feaa.sdbis.supplychain.calitate.application.query.FurnizorDetaliiView;
import ro.uaic.feaa.sdbis.supplychain.calitate.application.query.FurnizorListItemView;
import ro.uaic.feaa.sdbis.supplychain.calitate.application.query.InspectieListItemView;
import ro.uaic.feaa.sdbis.supplychain.calitate.application.query.InspectorListItemView;
import ro.uaic.feaa.sdbis.supplychain.calitate.application.query.MonitorizareFurnizoriView;
import ro.uaic.feaa.sdbis.supplychain.calitate.application.query.NCRListItemView;
import ro.uaic.feaa.sdbis.supplychain.calitate.domain.*;
import ro.uaic.feaa.sdbis.supplychain.calitate.domain.computation.CalitateDashboardView;
import ro.uaic.feaa.sdbis.supplychain.calitate.domain.policy.PoliticaSelectieAQL;
import ro.uaic.feaa.sdbis.supplychain.calitate.presentation.ActualizareFurnizorRequest;
import ro.uaic.feaa.sdbis.supplychain.calitate.presentation.CalificareFurnizorRequest;
import ro.uaic.feaa.sdbis.supplychain.calitate.presentation.CalculScorecardRequest;
import ro.uaic.feaa.sdbis.supplychain.calitate.presentation.CreeazaInspectorRequest;
import ro.uaic.feaa.sdbis.supplychain.calitate.presentation.FurnizorInregistratResponse;
import ro.uaic.feaa.sdbis.supplychain.calitate.presentation.InitiazaActiuneNCRRequest;
import ro.uaic.feaa.sdbis.supplychain.calitate.presentation.InregistreazaFurnizorRequest;
import ro.uaic.feaa.sdbis.supplychain.calitate.presentation.InregistreazaVerdictRequest;
import ro.uaic.feaa.sdbis.supplychain.calitate.presentation.InspectieProgramataResponse;
import ro.uaic.feaa.sdbis.supplychain.calitate.presentation.InspectorCreatResponse;
import ro.uaic.feaa.sdbis.supplychain.calitate.presentation.ProgrameazaInspectieRequest;
import ro.uaic.feaa.sdbis.supplychain.calitate.presentation.v1.dto.PlanAQLResponse;
import ro.uaic.feaa.sdbis.supplychain.calitate.presentation.v1.dto.SimulareAQLRequest;
import ro.uaic.feaa.sdbis.supplychain.calitate.presentation.v1.dto.StatisticiNCRView;
import ro.uaic.feaa.sdbis.supplychain.shared.*;
import ro.uaic.feaa.sdbis.supplychain.shared.dto.PagedResponse;
import ro.uaic.feaa.sdbis.supplychain.shared.util.ETagUtils;

import java.math.BigDecimal;
import java.net.URI;
import java.time.LocalDate;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Enterprise RESTful Controller v1 for the Quality & Supplier Assessment Bounded Context (Richardson Level 2+).
 */
@RestController
@Validated
@RequestMapping("/api/v1/calitate")
@Tag(name = "Calitate v1", description = "REST API v1 pentru managementul calitatii, furnizorilor, inspectiilor AQL si NCR")
public class CalitateV1Ctrl {

    private final CalitateApplicationService appService;
    private final CalitateQueryService queryService;
    private final FurnizorRepo furnizorRepo;
    private final InspectieRepo inspectieRepo;
    private final InspectorRepo inspectorRepo;
    private final NCRRepo ncrRepo;
    private final PoliticaSelectieAQL politicaAQL = new PoliticaSelectieAQL();

    public CalitateV1Ctrl(CalitateApplicationService appService,
                          CalitateQueryService queryService,
                          FurnizorRepo furnizorRepo,
                          InspectieRepo inspectieRepo,
                          InspectorRepo inspectorRepo,
                          NCRRepo ncrRepo) {
        this.appService = appService;
        this.queryService = queryService;
        this.furnizorRepo = furnizorRepo;
        this.inspectieRepo = inspectieRepo;
        this.inspectorRepo = inspectorRepo;
        this.ncrRepo = ncrRepo;
    }

    // ==========================================
    // 1. FURNIZORI
    // ==========================================

    @PostMapping(value = "/furnizori", consumes = MediaType.APPLICATION_JSON_VALUE)
    @PreAuthorize("hasAnyRole('ADMIN', 'PROCUREMENT', 'QUALITY')")
    @Operation(summary = "Inregistreaza un furnizor nou conform v1")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Furnizor inregistrat cu succes (contine header Location)"),
            @ApiResponse(responseCode = "400", description = "Payload invalid / eroare de validare"),
            @ApiResponse(responseCode = "409", description = "Furnizorul exista deja (conflict cod fiscal/IBAN)")
    })
    public ResponseEntity<FurnizorInregistratResponse> inregistreazaFurnizor(@Valid @RequestBody InregistreazaFurnizorRequest req) {
        if (req.getCodFiscal() == null || req.getCodFiscal().isBlank() || req.getDenumire() == null || req.getDenumire().isBlank()) {
            throw new IllegalArgumentException("Codul fiscal si denumirea sunt obligatorii");
        }

        Iban ibanVo = req.getIban() != null && !req.getIban().isBlank() ? new Iban(req.getIban()) : null;

        Set<Email> emails = new HashSet<>();
        if (req.getEmail() != null && !req.getEmail().isBlank()) {
            emails.add(new Email(req.getEmail()));
        }
        if (req.getEmailuri() != null) {
            for (String em : req.getEmailuri()) {
                if (em != null && !em.isBlank()) {
                    emails.add(new Email(em));
                }
            }
        }

        Set<String> categorii = req.getCategorii();
        if (categorii == null) {
            categorii = Collections.emptySet();
        }

        Adresa adresaVo = null;
        if (req.getAdresa() != null) {
            var a = req.getAdresa();
            boolean areDate = (a.getStrada() != null && !a.getStrada().isBlank())
                    || (a.getLocalitate() != null && !a.getLocalitate().isBlank())
                    || (a.getCodPostal() != null && !a.getCodPostal().isBlank());
            if (areDate) {
                String strada = a.getStrada() != null && !a.getStrada().isBlank() ? a.getStrada() : "";
                String numar = a.getNumar() != null && !a.getNumar().isBlank() ? a.getNumar() : "";
                String localitate = a.getLocalitate() != null && !a.getLocalitate().isBlank() ? a.getLocalitate() : "";
                String codPostal = a.getCodPostal() != null && !a.getCodPostal().isBlank() ? a.getCodPostal() : "";
                if (!strada.isBlank() && !numar.isBlank() && !localitate.isBlank() && !codPostal.isBlank()) {
                    adresaVo = new Adresa(strada, numar, localitate, codPostal);
                }
            }
        }

        ConditiiContractuale conditiiVo = null;
        if (req.getTermenPlataZile() != null || (req.getMoneda() != null && !req.getMoneda().isBlank())) {
            int termen = req.getTermenPlataZile() != null ? req.getTermenPlataZile() : 30;
            Currency mon;
            try {
                String rawMoneda = req.getMoneda() != null && !req.getMoneda().isBlank()
                        ? req.getMoneda().trim().toUpperCase() : "EUR";
                mon = Currency.getInstance(rawMoneda);
            } catch (Exception ex) {
                mon = Currency.getInstance("EUR");
            }
            conditiiVo = new ConditiiContractuale(termen, mon, Collections.emptyMap());
        }

        IdFurnizor id = appService.inregistreazaFurnizor(req.getCodFiscal(), req.getDenumire(), adresaVo, emails, ibanVo, categorii, conditiiVo);
        URI location = URI.create("/api/v1/calitate/furnizori/" + id.getValue());
        return ResponseEntity.created(location).body(new FurnizorInregistratResponse(id.getValue(), req.getCodFiscal(), "Candidat"));
    }

    @GetMapping("/furnizori")
    @PreAuthorize("hasAnyRole('ADMIN', 'PROCUREMENT', 'QUALITY')")
    @Operation(summary = "Listeaza furnizorii paginat uniform")
    public ResponseEntity<PagedResponse<FurnizorListItemView>> listeazaFurnizori(
            @RequestParam(required = false) String stare,
            @RequestParam(required = false) String search,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        int boundedSize = Math.min(Math.max(1, size), 100);
        return ResponseEntity.ok(queryService.listeazaFurnizoriPaged(stare, search, Math.max(0, page), boundedSize));
    }

    @GetMapping("/furnizori/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'PROCUREMENT', 'QUALITY')")
    @Operation(summary = "Obtine detaliile unui furnizor cu header ETag")
    public ResponseEntity<FurnizorDetaliiView> obtineDetaliiFurnizor(@PathVariable UUID id) {
        Furnizor f = furnizorRepo.findById(IdFurnizor.of(id))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Furnizorul nu a fost gasit: " + id));
        FurnizorDetaliiView view = queryService.obtineDetaliiFurnizor(IdFurnizor.of(id))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Furnizorul nu a fost gasit: " + id));
        return ResponseEntity.ok()
                .eTag(ETagUtils.formatETag(f.getVersion()))
                .body(view);
    }

    @PutMapping(value = "/furnizori/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    @PreAuthorize("hasAnyRole('ADMIN', 'PROCUREMENT', 'QUALITY')")
    @Operation(summary = "Actualizeaza profilul furnizorului cu verificare ETag (If-Match)")
    public ResponseEntity<FurnizorDetaliiView> actualizeazaFurnizor(
            @PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody ActualizareFurnizorRequest req) {
        Furnizor f = furnizorRepo.findById(IdFurnizor.of(id))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Furnizorul nu a fost gasit: " + id));
        ETagUtils.validateIfMatch(ifMatch, f.getVersion());

        Adresa adr = (req.strada() != null || req.numar() != null || req.localitate() != null || req.codPostal() != null)
                ? new Adresa(req.strada(), req.numar(), req.localitate(), req.codPostal())
                : f.getAdresa();
        Set<Email> emails = req.emailuri() != null
                ? req.emailuri().stream().map(Email::new).collect(Collectors.toSet())
                : f.getEmailuri();
        Iban iban = (req.iban() != null && !req.iban().isBlank()) ? new Iban(req.iban()) : f.getIban();
        ConditiiContractuale cond = f.getConditii();
        if (req.termenPlataZile() != null || (req.moneda() != null && !req.moneda().isBlank())) {
            int termen = req.termenPlataZile() != null
                    ? req.termenPlataZile()
                    : (cond != null ? cond.getTermenPlataZile() : 30);
            Currency mon = (req.moneda() != null && !req.moneda().isBlank())
                    ? Currency.getInstance(req.moneda().trim().toUpperCase())
                    : (cond != null && cond.getMoneda() != null ? cond.getMoneda() : Currency.getInstance("RON"));
            cond = new ConditiiContractuale(termen, mon,
                    cond != null ? cond.getPreturiNegociate() : Collections.emptyMap());
        }

        appService.actualizeazaProfilFurnizor(IdFurnizor.of(id), req.denumire(), adr, emails, iban, req.categorii(), cond);
        Furnizor actualizat = furnizorRepo.findById(IdFurnizor.of(id)).orElse(f);
        FurnizorDetaliiView view = queryService.obtineDetaliiFurnizor(IdFurnizor.of(id)).orElse(null);

        return ResponseEntity.ok()
                .eTag(ETagUtils.formatETag(actualizat.getVersion()))
                .body(view);
    }

    @DeleteMapping("/furnizori/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'PROCUREMENT', 'QUALITY')")
    @Operation(summary = "Sterge un furnizor (204 No Content)")
    public ResponseEntity<Void> stergeFurnizor(
            @PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch) {
        Furnizor f = furnizorRepo.findById(IdFurnizor.of(id))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Furnizorul nu a fost gasit: " + id));
        ETagUtils.validateIfMatch(ifMatch, f.getVersion());
        appService.stergeFurnizor(IdFurnizor.of(id));
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/furnizori/{id}/aprobari")
    @PreAuthorize("hasAnyRole('ADMIN', 'PROCUREMENT', 'QUALITY')")
    @Operation(summary = "Aproba furnizorul (tranzitie de stare sub-resursa)")
    public ResponseEntity<FurnizorDetaliiView> aprobaFurnizor(@PathVariable UUID id) {
        appService.calificaFurnizor(IdFurnizor.of(id), "APROBA", "Aprobare formala comisie calitate v1");
        Furnizor f = furnizorRepo.findById(IdFurnizor.of(id)).orElseThrow();
        FurnizorDetaliiView view = queryService.obtineDetaliiFurnizor(IdFurnizor.of(id)).orElse(null);
        return ResponseEntity.ok().eTag(ETagUtils.formatETag(f.getVersion())).body(view);
    }

    @PostMapping(value = "/furnizori/{id}/calificari", consumes = MediaType.APPLICATION_JSON_VALUE)
    @PreAuthorize("hasAnyRole('ADMIN', 'QUALITY')")
    @Operation(summary = "Inregistreaza decizia de calificare a furnizorului")
    public ResponseEntity<FurnizorDetaliiView> calificaFurnizor(
            @PathVariable UUID id,
            @Valid @RequestBody CalificareFurnizorRequest req) {
        appService.calificaFurnizor(IdFurnizor.of(id), req.decizie(), req.motiv());
        Furnizor f = furnizorRepo.findById(IdFurnizor.of(id)).orElseThrow();
        FurnizorDetaliiView view = queryService.obtineDetaliiFurnizor(IdFurnizor.of(id)).orElse(null);
        return ResponseEntity.ok().eTag(ETagUtils.formatETag(f.getVersion())).body(view);
    }

    @PostMapping("/furnizori/{id}/blocari")
    @PreAuthorize("hasAnyRole('ADMIN', 'PROCUREMENT', 'QUALITY')")
    @Operation(summary = "Blocheaza furnizorul")
    public ResponseEntity<Void> blocheazaFurnizor(@PathVariable UUID id, @RequestParam(required = false, defaultValue = "Blocare manuala v1") String motiv) {
        appService.blocheazaFurnizor(IdFurnizor.of(id), motiv);
        return ResponseEntity.ok().build();
    }

    @GetMapping("/furnizori/{id}/eligibil")
    @PreAuthorize("hasAnyRole('ADMIN', 'PROCUREMENT', 'QUALITY')")
    @Operation(summary = "Interogheaza eligibilitatea unui furnizor pentru comenzi")
    public ResponseEntity<Boolean> esteFurnizorEligibil(@PathVariable UUID id) {
        return ResponseEntity.ok(appService.esteFurnizorEligibil(IdFurnizor.of(id)));
    }

    @GetMapping("/furnizori/{id}/scorecards")
    @PreAuthorize("hasAnyRole('ADMIN', 'PROCUREMENT', 'QUALITY')")
    @Operation(summary = "Obtine scorecardurile lunare ale unui furnizor")
    public ResponseEntity<List<ScorecardLunarDTO>> obtineScorecards(@PathVariable UUID id) {
        return ResponseEntity.ok(queryService.obtineScorecarduriFurnizor(IdFurnizor.of(id)));
    }

    @PostMapping(value = "/furnizori/{id}/scorecards", consumes = MediaType.APPLICATION_JSON_VALUE)
    @PreAuthorize("hasAnyRole('ADMIN', 'QUALITY')")
    @Operation(summary = "Calculeaza scorecardul lunar pentru un furnizor")
    public ResponseEntity<List<ScorecardLunarDTO>> calculeazaScorecard(
            @PathVariable UUID id,
            @Valid @RequestBody CalculScorecardRequest req) {
        if (req.getAn() <= 0 || req.getLuna() <= 0) {
            throw new IllegalArgumentException("Anul si luna sunt obligatorii");
        }
        LocalDate start = LocalDate.of(req.getAn(), req.getLuna(), 1);
        LocalDate end = start.plusMonths(1).minusDays(1);
        appService.calculeazaScorecardLunar(new CalculScorecardCommand(
                IdFurnizor.of(id), new Perioada(start, end), BigDecimal.valueOf(req.getRataRespingere())
        ));
        return ResponseEntity.ok(queryService.obtineScorecarduriFurnizor(IdFurnizor.of(id)));
    }

    // ==========================================
    // RUTE NOI DIN GAP ANALYSIS (FURNIZORI SUB-RESOURCES)
    // ==========================================

    @GetMapping("/furnizori/{id}/inspectii")
    @PreAuthorize("hasAnyRole('ADMIN', 'PROCUREMENT', 'QUALITY')")
    @Operation(summary = "Gap Analysis: Obtine lista inspectiilor asociate unui furnizor")
    public ResponseEntity<PagedResponse<InspectieListItemView>> listeazaInspectiiFurnizor(
            @PathVariable UUID id,
            @RequestParam(required = false) String stare,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(queryService.listeazaInspectiiPaged(id, null, stare, page, size));
    }

    @GetMapping("/furnizori/{id}/ncr")
    @PreAuthorize("hasAnyRole('ADMIN', 'PROCUREMENT', 'QUALITY')")
    @Operation(summary = "Gap Analysis: Obtine rapoartele de non-conformitate ale unui furnizor")
    public ResponseEntity<PagedResponse<NCRListItemView>> listeazaNCRFurnizor(
            @PathVariable UUID id,
            @RequestParam(required = false) String stare,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(queryService.listeazaNCRPaged(id, stare, page, size));
    }

    // ==========================================
    // 2. INSPECTORI
    // ==========================================

    @PostMapping(value = "/inspectori", consumes = MediaType.APPLICATION_JSON_VALUE)
    @PreAuthorize("hasAnyRole('ADMIN', 'QUALITY')")
    @Operation(summary = "Creeaza un inspector de calitate nou")
    public ResponseEntity<InspectorCreatResponse> creeazaInspector(@Valid @RequestBody CreeazaInspectorRequest req) {
        UUID id = appService.creeazaInspector(req.getFirstName(), req.getLastName());
        URI location = URI.create("/api/v1/calitate/inspectori/" + id);
        return ResponseEntity.created(location).body(new InspectorCreatResponse(id));
    }

    @GetMapping("/inspectori")
    @PreAuthorize("hasAnyRole('ADMIN', 'QUALITY')")
    @Operation(summary = "Listeaza inspectorii de calitate paginat")
    public ResponseEntity<PagedResponse<InspectorListItemView>> listeazaInspectori(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(queryService.listeazaInspectoriPaged(page, size));
    }

    @GetMapping("/inspectori/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'QUALITY')")
    @Operation(summary = "Gap Analysis: Obtine profilul detaliat al unui inspector")
    public ResponseEntity<InspectorListItemView> obtineDetaliiInspector(@PathVariable UUID id) {
        InspectorCalitate insp = inspectorRepo.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Inspectorul nu a fost gasit: " + id));
        String nume = insp.getFullName() != null
                ? insp.getFullName().getFirstName() + " " + insp.getFullName().getLastName()
                : "Inspector";
        var certs = insp.getCertificari().stream()
                .map(c -> new InspectorListItemView.CertificareView(c.getDenumire(), c.getDataExpirare()))
                .toList();
        var disp = insp.getDisponibilitate().stream()
                .map(d -> new InspectorListItemView.DisponibilitateView(d.getDataInceput(), d.getDataFinalizare()))
                .toList();
        return ResponseEntity.ok(new InspectorListItemView(insp.getIdInspector(), nume, certs, disp));
    }

    @PostMapping("/inspectori/{id}/certificari")
    @PreAuthorize("hasAnyRole('ADMIN', 'QUALITY')")
    @Operation(summary = "Adauga o certificare profesionala inspectorului")
    public ResponseEntity<Void> adaugaCertificareInspector(
            @PathVariable UUID id,
            @RequestParam String denumire,
            @RequestParam String dataExpirare) {
        appService.adaugaCertificareInspector(id, denumire, LocalDate.parse(dataExpirare));
        return ResponseEntity.ok().build();
    }

    @PostMapping("/inspectori/{id}/disponibilitate")
    @PreAuthorize("hasAnyRole('ADMIN', 'QUALITY')")
    @Operation(summary = "Declara un interval de disponibilitate pentru inspector")
    public ResponseEntity<Void> declaraDisponibilitateInspector(
            @PathVariable UUID id,
            @RequestParam String deLa,
            @RequestParam String panaLa) {
        appService.declaraDisponibilitateInspector(id, LocalDate.parse(deLa), LocalDate.parse(panaLa));
        return ResponseEntity.ok().build();
    }

    // ==========================================
    // 3. INSPECTII & SIMULARE AQL
    // ==========================================

    @PostMapping(value = "/aql/simulare-esantion", consumes = MediaType.APPLICATION_JSON_VALUE)
    @PreAuthorize("hasAnyRole('ADMIN', 'QUALITY')")
    @Operation(summary = "Gap Analysis: Simuleaza dimensiunea esantionului si criteriile AQL conform ISO 2859-1")
    public ResponseEntity<PlanAQLResponse> simuleazaAQL(@Valid @RequestBody SimulareAQLRequest req) {
        PoliticaSelectieAQL.RegimInspectie regim = politicaAQL.determinaRegim(req.calificativ());
        PlanAQL plan = politicaAQL.determinaPlan(req.calificativ(), req.marimeLot());
        return ResponseEntity.ok(new PlanAQLResponse(
                regim.name(),
                plan.getNivelAQL(),
                plan.getDimensiuneEsantion(),
                plan.getNumarAcceptare(),
                plan.getNumarRespingere()
        ));
    }

    @PostMapping(value = "/inspectii", consumes = MediaType.APPLICATION_JSON_VALUE)
    @PreAuthorize("hasAnyRole('ADMIN', 'QUALITY', 'WAREHOUSE')")
    @Operation(summary = "Programeaza o inspectie de calitate")
    public ResponseEntity<InspectieProgramataResponse> programeazaInspectie(@Valid @RequestBody ProgrameazaInspectieRequest req) {
        BigDecimal nivelAql = req.nivelAql() != null ? req.nivelAql() : BigDecimal.valueOf(1.5);
        int esantion = req.dimensiuneEsantion() != null ? req.dimensiuneEsantion() : 50;
        int acceptare = req.numarAcceptare() != null ? req.numarAcceptare() : 1;
        PlanAQL plan = new PlanAQL(nivelAql, esantion, acceptare, acceptare + 1);

        LocalDate start = req.dataInceput() != null ? req.dataInceput() : LocalDate.now();
        LocalDate end = req.dataSfarsit() != null ? req.dataSfarsit() : start.plusDays(7);
        Perioada perioada = new Perioada(start, end);

        UUID inspectieId = appService.programeazaInspectie(
                IdLot.of(req.lotId()),
                IdComanda.of(req.comandaId()),
                IdFurnizor.of(req.furnizorId()),
                CodMaterial.of(req.codMaterial()),
                plan,
                perioada
        );
        return ResponseEntity.status(HttpStatus.CREATED).body(new InspectieProgramataResponse(inspectieId, "Programata"));
    }

    @GetMapping("/inspectii")
    @PreAuthorize("hasAnyRole('ADMIN', 'QUALITY')")
    @Operation(summary = "Listeaza inspectiile de calitate paginat")
    public ResponseEntity<PagedResponse<InspectieListItemView>> listeazaInspectii(
            @RequestParam(required = false) UUID furnizorId,
            @RequestParam(required = false) UUID inspectorId,
            @RequestParam(required = false) String stare,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(queryService.listeazaInspectiiPaged(furnizorId, inspectorId, stare, page, size));
    }

    @GetMapping("/inspectii/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'QUALITY')")
    @Operation(summary = "Obtine detaliile unei inspectii cu header ETag")
    public ResponseEntity<InspectieListItemView> obtineDetaliiInspectie(@PathVariable UUID id) {
        InspectieCalitate insp = inspectieRepo.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Inspectia nu a fost gasita: " + id));
        InspectieListItemView view = queryService.obtineDetaliiInspectie(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Inspectia nu a fost gasita: " + id));
        return ResponseEntity.ok()
                .eTag(ETagUtils.formatETag(insp.getVersion()))
                .body(view);
    }

    @PostMapping("/inspectii/{id}/alocare")
    @PreAuthorize("hasAnyRole('ADMIN', 'QUALITY')")
    @Operation(summary = "Aloca un inspector pe inspectie")
    public ResponseEntity<Void> alocaInspector(@PathVariable UUID id, @RequestParam UUID inspectorId) {
        appService.alocaInspector(new AlocaInspectorCommand(id, inspectorId));
        return ResponseEntity.ok().build();
    }

    @PostMapping("/inspectii/{id}/start")
    @PreAuthorize("hasAnyRole('ADMIN', 'QUALITY')")
    @Operation(summary = "Marcheaza inceperea inspectiei")
    public ResponseEntity<Void> incepeInspectie(@PathVariable UUID id) {
        appService.incepeInspectie(new IncepeInspectieCommand(id));
        return ResponseEntity.ok().build();
    }

    @PostMapping(value = "/inspectii/{id}/verdict", consumes = MediaType.APPLICATION_JSON_VALUE)
    @PreAuthorize("hasAnyRole('ADMIN', 'QUALITY')")
    @Operation(summary = "Inregistreaza verdictul inspectiei de calitate")
    public ResponseEntity<Void> inregistreazaVerdict(
            @PathVariable UUID id,
            @Valid @RequestBody InregistreazaVerdictRequest req) {
        appService.inregistreazaVerdict(new InregistreazaVerdictCommand(id, req.getDefecteGasite()));
        return ResponseEntity.ok().build();
    }

    @PostMapping("/inspectii/{id}/reinspectie")
    @PreAuthorize("hasAnyRole('ADMIN', 'QUALITY')")
    @Operation(summary = "Solicita reinspectie")
    public ResponseEntity<Void> solicitaReinspectie(@PathVariable UUID id) {
        appService.solicitaReinspectie(id);
        return ResponseEntity.ok().build();
    }

    // ==========================================
    // 4. NON-CONFORMANTE (NCR)
    // ==========================================

    @GetMapping("/ncr")
    @PreAuthorize("hasAnyRole('ADMIN', 'QUALITY')")
    @Operation(summary = "Listeaza rapoartele de non-conformitate (NCR) paginat")
    public ResponseEntity<PagedResponse<NCRListItemView>> listeazaNCR(
            @RequestParam(required = false) UUID furnizorId,
            @RequestParam(required = false) String stare,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(queryService.listeazaNCRPaged(furnizorId, stare, page, size));
    }

    @GetMapping("/ncr/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'QUALITY')")
    @Operation(summary = "Obtine detaliile unui raport de non-conformitate")
    public ResponseEntity<NCRListItemView> obtineDetaliiNCR(@PathVariable UUID id) {
        RaportNeconformitate ncr = ncrRepo.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Raportul NCR nu a fost gasit: " + id));
        NCRListItemView view = queryService.obtineDetaliiNCR(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Raportul NCR nu a fost gasit: " + id));
        return ResponseEntity.ok()
                .eTag(ETagUtils.formatETag(ncr.getVersion()))
                .body(view);
    }

    @PostMapping("/ncr/{id}/cauza")
    @PreAuthorize("hasAnyRole('ADMIN', 'QUALITY')")
    @Operation(summary = "Inregistreaza analiza cauzei radacina pentru NCR")
    public ResponseEntity<Void> analizeazaCauzaNCR(@PathVariable UUID id, @RequestParam String cauza) {
        appService.analizeazaCauzaNCR(id, cauza);
        return ResponseEntity.ok().build();
    }

    @PostMapping(value = "/ncr/{id}/actiune", consumes = MediaType.APPLICATION_JSON_VALUE)
    @PreAuthorize("hasAnyRole('ADMIN', 'QUALITY')")
    @Operation(summary = "Initiaza actiune corectiva CAPA pentru NCR")
    public ResponseEntity<Void> initiazaActiuneNCR(
            @PathVariable UUID id,
            @Valid @RequestBody InitiazaActiuneNCRRequest req) {
        if (req.getDescriere() == null || req.getResponsabil() == null || req.getTermen() == null) {
            throw new IllegalArgumentException("Descrierea, responsabilul si termenul sunt obligatorii");
        }
        appService.initiazaActiuneNCR(id, req.getDescriere(), req.getResponsabil(), LocalDate.parse(req.getTermen()));
        return ResponseEntity.ok().build();
    }

    @PostMapping("/ncr/{id}/verificare")
    @PreAuthorize("hasAnyRole('ADMIN', 'QUALITY')")
    @Operation(summary = "Verifica eficacitatea actiunii corective NCR")
    public ResponseEntity<Void> verificaNCR(@PathVariable UUID id) {
        appService.verificaNCR(id);
        return ResponseEntity.ok().build();
    }

    @GetMapping("/ncr/statistici")
    @PreAuthorize("hasAnyRole('ADMIN', 'QUALITY')")
    @Operation(summary = "Gap Analysis: Statistici agregate NCR (distributie pe stare si actiuni corective)")
    public ResponseEntity<StatisticiNCRView> obtineStatisticiNCR() {
        var counts = ncrRepo.countGroupByStare();
        long deschise = counts.getOrDefault(StareNCR.Deschis, 0L);
        long inAnaliza = counts.getOrDefault(StareNCR.InAnalizaCauzei, 0L)
                + counts.getOrDefault(StareNCR.ActiuneCorectivaInCurs, 0L);
        long inchise = counts.getOrDefault(StareNCR.Inchis, 0L)
                + counts.getOrDefault(StareNCR.Verificat, 0L);
        long escaladate = counts.getOrDefault(StareNCR.Escaladat, 0L);
        long total = counts.values().stream().mapToLong(Long::longValue).sum();
        double procent = (total > 0) ? ((double) inchise / total) * 100.0 : 100.0;

        return ResponseEntity.ok(new StatisticiNCRView(total, deschise, inAnaliza, inchise, escaladate, procent));
    }

    // ==========================================
    // 5. DASHBOARD & RAPOARTE
    // ==========================================

    @GetMapping("/dashboard")
    @PreAuthorize("hasAnyRole('ADMIN', 'QUALITY')")
    @Operation(summary = "Dashboard consolidat indicatori calitate")
    public ResponseEntity<CalitateDashboardView> obtineDashboard() {
        return ResponseEntity.ok(queryService.obtineDashboardCalitate());
    }

    @GetMapping("/rapoarte/monitorizare")
    @PreAuthorize("hasAnyRole('ADMIN', 'PROCUREMENT', 'QUALITY')")
    @Operation(summary = "Raport monitorizare performanta calitate furnizori")
    public ResponseEntity<List<MonitorizareFurnizoriView>> obtineMonitorizare() {
        return ResponseEntity.ok(queryService.obtineMonitorizareFurnizori());
    }
}
