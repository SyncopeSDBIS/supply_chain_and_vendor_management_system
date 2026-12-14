package ro.uaic.feaa.sdbis.supplychain.calitate.presentation;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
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
import ro.uaic.feaa.sdbis.supplychain.calitate.domain.Adresa;
import ro.uaic.feaa.sdbis.supplychain.calitate.domain.ConditiiContractuale;
import ro.uaic.feaa.sdbis.supplychain.calitate.domain.Email;
import ro.uaic.feaa.sdbis.supplychain.calitate.domain.Iban;
import ro.uaic.feaa.sdbis.supplychain.calitate.domain.PlanAQL;
import ro.uaic.feaa.sdbis.supplychain.calitate.domain.computation.CalitateDashboardView;
import ro.uaic.feaa.sdbis.supplychain.shared.CodMaterial;
import ro.uaic.feaa.sdbis.supplychain.shared.IdComanda;
import ro.uaic.feaa.sdbis.supplychain.shared.IdFurnizor;
import ro.uaic.feaa.sdbis.supplychain.shared.IdLot;
import ro.uaic.feaa.sdbis.supplychain.shared.Perioada;
import ro.uaic.feaa.sdbis.supplychain.shared.dto.PagedResponse;

import java.math.BigDecimal;
import java.net.URI;
import java.time.LocalDate;
import java.util.Collections;
import java.util.Currency;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.NoSuchElementException;

/**
 * REST Controller for the Quality & Supplier Management Bounded Context.
 * <p>
 * Provides HTTP endpoints for candidate supplier registration, AQL quality
 * inspections,
 * non-conformance reporting (NCR), inspector certifications, and supplier
 * monitoring scorecards.
 * </p>
 */
@RestController
@Validated
@RequestMapping({ "", "/api" })
@Tag(name = "Calitate", description = "Management calitate, eligibilitate furnizori, inspectii AQL si rapoarte NCR")
public class CalitateCtrl {

    private final CalitateApplicationService appService;
    private final CalitateQueryService queryService;

    public CalitateCtrl(CalitateApplicationService appService, CalitateQueryService queryService) {
        this.appService = appService;
        this.queryService = queryService;
    }

    @PostMapping(value = "/furnizori", consumes = MediaType.APPLICATION_JSON_VALUE)
    @PreAuthorize("hasAnyRole('ADMIN', 'PROCUREMENT', 'QUALITY')")
    @Operation(summary = "Inregistreaza un furnizor nou (JSON payload)")
    public ResponseEntity<FurnizorInregistratResponse> inregistreazaFurnizorJson(
            @Valid @RequestBody InregistreazaFurnizorRequest req) {
        return processInregistreazaFurnizor(req);
    }

    @PostMapping(value = "/furnizori")
    @PreAuthorize("hasAnyRole('ADMIN', 'PROCUREMENT', 'QUALITY')")
    @Operation(summary = "Inregistreaza un furnizor nou (Form / URL-encoded payload)")
    public ResponseEntity<FurnizorInregistratResponse> inregistreazaFurnizorForm(
            @Valid @ModelAttribute InregistreazaFurnizorRequest req) {
        return processInregistreazaFurnizor(req);
    }

    private ResponseEntity<FurnizorInregistratResponse> processInregistreazaFurnizor(InregistreazaFurnizorRequest req) {
        if (req.getCodFiscal() == null || req.getCodFiscal().isBlank() || req.getDenumire() == null
                || req.getDenumire().isBlank()) {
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
                        ? req.getMoneda().trim().toUpperCase()
                        : "EUR";
                mon = Currency.getInstance(rawMoneda);
            } catch (Exception ex) {
                mon = Currency.getInstance("EUR");
            }
            conditiiVo = new ConditiiContractuale(termen, mon, Collections.emptyMap());
        }

        IdFurnizor id = appService.inregistreazaFurnizor(req.getCodFiscal(), req.getDenumire(), adresaVo, emails,
                ibanVo, categorii, conditiiVo);
        return ResponseEntity.created(URI.create("/api/furnizori/" + id.getValue()))
                .body(new FurnizorInregistratResponse(id.getValue(), req.getCodFiscal(), "Candidat"));
    }

    @GetMapping(value = "/furnizori/{id}/eligibil", produces = { MediaType.APPLICATION_JSON_VALUE,
            MediaType.APPLICATION_XML_VALUE })
    @PreAuthorize("hasAnyRole('ADMIN', 'PROCUREMENT', 'QUALITY')")
    @Operation(summary = "Interogare eligibilitate furnizor pentru comenzi")
    public ResponseEntity<Boolean> esteFurnizorEligibil(@PathVariable UUID id) {
        boolean eligibil = appService.esteFurnizorEligibil(IdFurnizor.of(id));
        return ResponseEntity.ok(eligibil);
    }

    @PutMapping(value = "/furnizori/{id}", consumes = { MediaType.APPLICATION_JSON_VALUE,
            MediaType.APPLICATION_XML_VALUE, MediaType.APPLICATION_FORM_URLENCODED_VALUE })
    @PreAuthorize("hasAnyRole('ADMIN', 'PROCUREMENT', 'QUALITY')")
    @Operation(summary = "Actualizeaza profilul furnizorului")
    public ResponseEntity<Void> actualizeazaProfilFurnizor(@PathVariable UUID id,
            @RequestBody(required = false) ActualizareFurnizorRequest req,
            @RequestParam(required = false) String denumire,
            @RequestParam(required = false) String iban) {
        String finalDenumire = (req != null && req.denumire() != null) ? req.denumire() : denumire;
        String rawIban = (req != null && req.iban() != null) ? req.iban() : iban;
        Iban ibanVo = rawIban != null && !rawIban.isBlank() ? new Iban(rawIban) : null;

        Adresa adresaVo = null;
        if (req != null && (req.strada() != null || req.localitate() != null || req.codPostal() != null)) {
            adresaVo = new Adresa(
                    req.strada() != null ? req.strada() : "",
                    req.numar() != null ? req.numar() : "",
                    req.localitate() != null ? req.localitate() : "",
                    req.codPostal() != null ? req.codPostal() : "");
        }

        Set<Email> emails = null;
        if (req != null && req.emailuri() != null) {
            emails = new HashSet<>();
            for (String em : req.emailuri()) {
                if (em != null && !em.isBlank()) {
                    emails.add(new Email(em));
                }
            }
        }

        ConditiiContractuale conditiiVo = null;
        if (req != null && (req.termenPlataZile() != null || req.moneda() != null)) {
            int termen = req.termenPlataZile() != null ? req.termenPlataZile() : 30;
            Currency mon;
            try {
                mon = Currency.getInstance(req.moneda() != null ? req.moneda() : "EUR");
            } catch (Exception ex) {
                mon = Currency.getInstance("EUR");
            }
            conditiiVo = new ConditiiContractuale(termen, mon, Collections.emptyMap());
        }

        appService.actualizeazaProfilFurnizor(IdFurnizor.of(id), finalDenumire, adresaVo, emails, ibanVo,
                req != null ? req.categorii() : null, conditiiVo);
        return ResponseEntity.ok().build();
    }

    @DeleteMapping("/furnizori/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'PROCUREMENT', 'QUALITY')")
    @Operation(summary = "Sterge sau dezactiveaza un furnizor")
    public ResponseEntity<Void> stergeFurnizor(@PathVariable UUID id) {
        appService.stergeFurnizor(IdFurnizor.of(id));
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/furnizori/{id}/aprobare")
    @PreAuthorize("hasAnyRole('ADMIN', 'PROCUREMENT', 'QUALITY')")
    @Operation(summary = "Aproba furnizorul ca partener calificat")
    public ResponseEntity<Void> aprobaFurnizor(@PathVariable UUID id) {
        appService.calificaFurnizor(IdFurnizor.of(id), "APROBA", "Aprobat de Director Calitate");
        return ResponseEntity.ok().build();
    }

    @PostMapping("/furnizori/{id}/reactivare")
    @PreAuthorize("hasAnyRole('ADMIN', 'QUALITY')")
    @Operation(summary = "Reactiveaza un furnizor Suspendat sau Blocat si il trimite la re-evaluare AVL")
    public ResponseEntity<Void> reactiveazaFurnizor(@PathVariable UUID id,
            @RequestParam(required = false, defaultValue = "Re-evaluare AVL aprobata") String motiv) {
        appService.reactiveazaFurnizor(IdFurnizor.of(id), motiv);
        return ResponseEntity.ok().build();
    }

    @PostMapping(value = "/furnizori/{id}/calificare", consumes = { MediaType.APPLICATION_JSON_VALUE,
            MediaType.ALL_VALUE })
    @PreAuthorize("hasAnyRole('ADMIN', 'QUALITY')")
    @Operation(summary = "Califica sau respinge furnizorul")
    public ResponseEntity<Void> calificaFurnizor(@PathVariable UUID id,
            @RequestBody(required = false) CalificareFurnizorRequest body,
            @RequestParam(required = false) String decizie,
            @RequestParam(required = false) String motiv) {
        String finalDecizie = (body != null && body.decizie() != null && !body.decizie().isBlank())
                ? body.decizie()
                : (decizie != null && !decizie.isBlank() ? decizie : "APROBA");
        String finalMotiv = (body != null && body.motiv() != null)
                ? body.motiv()
                : (motiv != null ? motiv : "");
        appService.calificaFurnizor(IdFurnizor.of(id), finalDecizie, finalMotiv);
        return ResponseEntity.ok().build();
    }

    @PostMapping("/furnizori/{id}/blocare")
    @PreAuthorize("hasAnyRole('ADMIN', 'PROCUREMENT', 'QUALITY')")
    @Operation(summary = "Blocheaza un furnizor")
    public ResponseEntity<Void> blocheazaFurnizor(@PathVariable UUID id,
            @RequestParam(required = false, defaultValue = "Blocat administrativ") String motiv) {
        appService.blocheazaFurnizor(IdFurnizor.of(id), motiv);
        return ResponseEntity.ok().build();
    }

    @PostMapping("/furnizori/{id}/suspendare")
    @PreAuthorize("hasAnyRole('ADMIN', 'PROCUREMENT', 'QUALITY')")
    @Operation(summary = "Suspenda un furnizor")
    public ResponseEntity<Void> suspendaFurnizor(@PathVariable UUID id,
            @RequestParam(required = false, defaultValue = "Suspendat administrativ") String motiv) {
        appService.suspendaFurnizor(IdFurnizor.of(id), motiv);
        return ResponseEntity.ok().build();
    }

    @PostMapping(value = "/inspectori", consumes = MediaType.APPLICATION_JSON_VALUE)
    @PreAuthorize("hasAnyRole('ADMIN', 'QUALITY')")
    @Operation(summary = "Inregistreaza un inspector de calitate (JSON payload)")
    public ResponseEntity<InspectorCreatResponse> creeazaInspectorJson(
            @Valid @RequestBody CreeazaInspectorRequest req) {
        return processCreeazaInspector(req);
    }

    @PostMapping(value = "/inspectori")
    @PreAuthorize("hasAnyRole('ADMIN', 'QUALITY')")
    @Operation(summary = "Inregistreaza un inspector de calitate (Form payload)")
    public ResponseEntity<InspectorCreatResponse> creeazaInspectorForm(
            @Valid @ModelAttribute CreeazaInspectorRequest req) {
        return processCreeazaInspector(req);
    }

    private ResponseEntity<InspectorCreatResponse> processCreeazaInspector(CreeazaInspectorRequest req) {
        if (req.getFirstName() == null || req.getFirstName().isBlank() || req.getLastName() == null
                || req.getLastName().isBlank()) {
            throw new IllegalArgumentException("Prenumele si numele inspectorului sunt obligatorii");
        }

        UUID id = appService.creeazaInspector(req.getFirstName(), req.getLastName());
        return new ResponseEntity<>(new InspectorCreatResponse(id), HttpStatus.CREATED);
    }

    @PostMapping("/inspectori/{id}/certificari")
    @PreAuthorize("hasAnyRole('ADMIN', 'QUALITY')")
    @Operation(summary = "Adauga certificare profesionala inspectorului")
    public ResponseEntity<Void> adaugaCertificare(@PathVariable UUID id,
            @RequestParam String denumire,
            @RequestParam String dataExpirare) {
        appService.adaugaCertificareInspector(id, denumire, LocalDate.parse(dataExpirare));
        return ResponseEntity.ok().build();
    }

    @PostMapping("/inspectori/{id}/disponibilitate")
    @PreAuthorize("hasAnyRole('ADMIN', 'QUALITY')")
    @Operation(summary = "Declara intervalul de disponibilitate al inspectorului")
    public ResponseEntity<Void> declaraDisponibilitate(@PathVariable UUID id,
            @RequestParam String deLa,
            @RequestParam String panaLa) {
        appService.declaraDisponibilitateInspector(id, LocalDate.parse(deLa), LocalDate.parse(panaLa));
        return ResponseEntity.ok().build();
    }

    @PostMapping("/inspectii/{id}/alocare")
    @PreAuthorize("hasAnyRole('ADMIN', 'QUALITY')")
    @Operation(summary = "Aloca un inspector unei inspectii programate")
    public ResponseEntity<Void> alocaInspector(@PathVariable UUID id, @RequestParam UUID inspectorId) {
        appService.alocaInspector(new AlocaInspectorCommand(id, inspectorId));
        return ResponseEntity.ok().build();
    }

    @PostMapping("/inspectii/{id}/start")
    @PreAuthorize("hasAnyRole('ADMIN', 'QUALITY')")
    @Operation(summary = "Incepe inspectia de calitate")
    public ResponseEntity<Void> incepeInspectie(@PathVariable UUID id) {
        appService.incepeInspectie(new IncepeInspectieCommand(id));
        return ResponseEntity.ok().build();
    }

    @PostMapping(value = "/inspectii/{id}/verdict", consumes = MediaType.APPLICATION_JSON_VALUE)
    @PreAuthorize("hasAnyRole('ADMIN', 'QUALITY')")
    @Operation(summary = "Inregistreaza verdictul inspectiei (JSON payload)")
    public ResponseEntity<Void> inregistreazaVerdictJson(@PathVariable UUID id,
            @Valid @RequestBody InregistreazaVerdictRequest req) {
        appService.inregistreazaVerdict(new InregistreazaVerdictCommand(id, req.getDefecteGasite()));
        return ResponseEntity.ok().build();
    }

    @PostMapping(value = "/inspectii/{id}/verdict")
    @PreAuthorize("hasAnyRole('ADMIN', 'QUALITY')")
    @Operation(summary = "Inregistreaza verdictul inspectiei (Form payload)")
    public ResponseEntity<Void> inregistreazaVerdictForm(@PathVariable UUID id,
            @Valid @ModelAttribute InregistreazaVerdictRequest req) {
        appService.inregistreazaVerdict(new InregistreazaVerdictCommand(id, req.getDefecteGasite()));
        return ResponseEntity.ok().build();
    }

    @PostMapping("/inspectii/{id}/reinspectie")
    @PreAuthorize("hasAnyRole('ADMIN', 'QUALITY')")
    @Operation(summary = "Solicita o reinspectie de calitate")
    public ResponseEntity<Void> solicitaReinspectie(@PathVariable UUID id) {
        appService.solicitaReinspectie(id);
        return ResponseEntity.ok().build();
    }

    @PostMapping("/ncr/{id}/cauza")
    @PreAuthorize("hasAnyRole('ADMIN', 'QUALITY')")
    @Operation(summary = "Inregistreaza analiza cauzei radacina a non-conformitatii")
    public ResponseEntity<Void> analizeazaCauzaNCR(@PathVariable UUID id, @RequestParam String cauza) {
        appService.analizeazaCauzaNCR(id, cauza);
        return ResponseEntity.ok().build();
    }

    @PostMapping(value = "/ncr/{id}/actiune", consumes = MediaType.APPLICATION_JSON_VALUE)
    @PreAuthorize("hasAnyRole('ADMIN', 'QUALITY')")
    @Operation(summary = "Initiaza o actiune corectiva/preventiva CAPA (JSON payload)")
    public ResponseEntity<Void> initiazaActiuneNCRJson(@PathVariable UUID id,
            @Valid @RequestBody InitiazaActiuneNCRRequest req) {
        return processInitiazaActiuneNCR(id, req);
    }

    @PostMapping(value = "/ncr/{id}/actiune")
    @PreAuthorize("hasAnyRole('ADMIN', 'QUALITY')")
    @Operation(summary = "Initiaza o actiune corectiva/preventiva CAPA (Form payload)")
    public ResponseEntity<Void> initiazaActiuneNCRForm(@PathVariable UUID id,
            @Valid @ModelAttribute InitiazaActiuneNCRRequest req) {
        return processInitiazaActiuneNCR(id, req);
    }

    private ResponseEntity<Void> processInitiazaActiuneNCR(UUID id, InitiazaActiuneNCRRequest req) {
        if (req.getDescriere() == null || req.getResponsabil() == null || req.getTermen() == null) {
            throw new IllegalArgumentException("Descrierea, responsabilul si termenul sunt obligatorii");
        }
        appService.initiazaActiuneNCR(id, req.getDescriere(), req.getResponsabil(), LocalDate.parse(req.getTermen()));
        return ResponseEntity.ok().build();
    }

    @PostMapping("/ncr/{id}/verificare")
    @PreAuthorize("hasAnyRole('ADMIN', 'QUALITY')")
    @Operation(summary = "Verifica eficacitatea actiunii NCR")
    public ResponseEntity<Void> verificaNCR(@PathVariable UUID id) {
        appService.verificaNCR(id);
        return ResponseEntity.ok().build();
    }

    @PostMapping("/ncr/{id}/inchidere")
    @PreAuthorize("hasAnyRole('ADMIN', 'QUALITY')")
    @Operation(summary = "Inchide raportul de non-conformitate")
    public ResponseEntity<Void> inchideNCR(@PathVariable UUID id) {
        appService.inchideNCR(id);
        return ResponseEntity.ok().build();
    }

    @PostMapping("/ncr/{id}/escaladare")
    @PreAuthorize("hasAnyRole('ADMIN', 'QUALITY')")
    @Operation(summary = "Escaladeaza raportul de non-conformitate")
    public ResponseEntity<Void> escaladeazaNCR(@PathVariable UUID id) {
        appService.escaladeazaNCR(id);
        return ResponseEntity.ok().build();
    }

    @PostMapping("/ncr/{id}/redeschidere")
    @PreAuthorize("hasAnyRole('ADMIN', 'QUALITY')")
    @Operation(summary = "Redeschide analiza cauzei radacina (din Escaladat, Verificat sau CAPA)")
    public ResponseEntity<Void> redeschideNCR(@PathVariable UUID id,
            @RequestParam(required = false, defaultValue = "Reopened for further 8D root cause review") String motiv) {
        appService.redeschideNCR(id, motiv);
        return ResponseEntity.ok().build();
    }

    @PostMapping("/ncr/{id}/anulare")
    @PreAuthorize("hasAnyRole('ADMIN', 'QUALITY')")
    @Operation(summary = "Anuleaza un raport NCR deschis eronat sau duplicat")
    public ResponseEntity<Void> anuleazaNCR(@PathVariable UUID id,
            @RequestParam(required = false, defaultValue = "False positive / duplicate report") String motiv) {
        appService.anuleazaNCR(id, motiv);
        return ResponseEntity.ok().build();
    }

    @PostMapping(value = "/furnizori/{id}/scorecard-lunar", consumes = MediaType.APPLICATION_JSON_VALUE)
    @PreAuthorize("hasAnyRole('ADMIN', 'QUALITY')")
    @Operation(summary = "Calculeaza scorecardul lunar pentru un furnizor (JSON payload)")
    public ResponseEntity<Void> calculeazaScorecardJson(@PathVariable UUID id,
            @Valid @RequestBody CalculScorecardRequest req) {
        return processCalculScorecard(id, req);
    }

    @PostMapping(value = "/furnizori/{id}/scorecard-lunar")
    @PreAuthorize("hasAnyRole('ADMIN', 'QUALITY')")
    @Operation(summary = "Calculeaza scorecardul lunar pentru un furnizor (Form payload)")
    public ResponseEntity<Void> calculeazaScorecardForm(@PathVariable UUID id,
            @Valid @ModelAttribute CalculScorecardRequest req) {
        return processCalculScorecard(id, req);
    }

    private ResponseEntity<Void> processCalculScorecard(UUID id, CalculScorecardRequest req) {
        if (req.getAn() <= 0 || req.getLuna() <= 0) {
            throw new IllegalArgumentException("Anul si luna sunt obligatorii");
        }
        LocalDate start = LocalDate.of(req.getAn(), req.getLuna(), 1);
        LocalDate end = start.plusMonths(1).minusDays(1);
        appService.calculeazaScorecardLunar(new CalculScorecardCommand(
                IdFurnizor.of(id), new Perioada(start, end), BigDecimal.valueOf(req.getRataRespingere())));
        return ResponseEntity.ok().build();
    }

    @GetMapping("/calitate/dashboard")
    @PreAuthorize("hasAnyRole('ADMIN', 'QUALITY')")
    @Operation(summary = "Obtine tabloul de bord global pentru indicatorii de calitate")
    public ResponseEntity<CalitateDashboardView> obtineDashboardCalitate() {
        return ResponseEntity.ok(queryService.obtineDashboardCalitate());
    }

    @GetMapping("/furnizori/rapoarte/monitorizare")
    @PreAuthorize("hasAnyRole('ADMIN', 'PROCUREMENT', 'QUALITY')")
    @Operation(summary = "Obtine raportul de monitorizare a furnizorilor")
    public ResponseEntity<List<MonitorizareFurnizoriView>> obtineMonitorizareFurnizori() {
        return ResponseEntity.ok(queryService.obtineMonitorizareFurnizori());
    }

    @GetMapping(value = "/furnizori", produces = { MediaType.APPLICATION_JSON_VALUE, MediaType.APPLICATION_XML_VALUE })
    @PreAuthorize("hasAnyRole('ADMIN', 'PROCUREMENT', 'QUALITY')")
    @Operation(summary = "Listeaza furnizorii paginat (suporta paged=true pentru metadata)")
    public ResponseEntity<?> listeazaFurnizori(
            @RequestParam(required = false) String stare,
            @RequestParam(required = false) String search,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false, defaultValue = "false") boolean paged) {
        List<FurnizorListItemView> items = queryService.listeazaFurnizori(stare, search, page, size);
        if (paged) {
            return ResponseEntity.ok(queryService.listeazaFurnizoriPaged(stare, search, page, size));
        }
        return ResponseEntity.ok(items);
    }

    @GetMapping(value = "/furnizori/{id}", produces = { MediaType.APPLICATION_JSON_VALUE,
            MediaType.APPLICATION_XML_VALUE })
    @PreAuthorize("hasAnyRole('ADMIN', 'PROCUREMENT', 'QUALITY')")
    @Operation(summary = "Obtine detaliile unui furnizor")
    public ResponseEntity<FurnizorDetaliiView> obtineDetaliiFurnizor(@PathVariable UUID id) {
        FurnizorDetaliiView view = queryService.obtineDetaliiFurnizor(IdFurnizor.of(id))
                .orElseThrow(() -> new NoSuchElementException("Furnizorul nu a fost gasit: " + id));
        return ResponseEntity.ok(view);
    }

    @GetMapping(value = "/furnizori/{id}/scorecards", produces = { MediaType.APPLICATION_JSON_VALUE,
            MediaType.APPLICATION_XML_VALUE })
    @PreAuthorize("hasAnyRole('ADMIN', 'PROCUREMENT', 'QUALITY')")
    @Operation(summary = "Obtine istoricul de scorecarduri lunare pentru un furnizor")
    public ResponseEntity<List<ScorecardLunarDTO>> obtineScorecarduriFurnizor(@PathVariable UUID id) {
        return ResponseEntity.ok(queryService.obtineScorecarduriFurnizor(IdFurnizor.of(id)));
    }

    @PostMapping(value = "/inspectii", consumes = MediaType.APPLICATION_JSON_VALUE)
    @PreAuthorize("hasAnyRole('ADMIN', 'QUALITY', 'WAREHOUSE')")
    @Operation(summary = "Programeaza o noua inspectie de calitate")
    public ResponseEntity<InspectieProgramataResponse> programeazaInspectie(
            @Valid @RequestBody ProgrameazaInspectieRequest req) {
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
                perioada);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(new InspectieProgramataResponse(inspectieId, "Programata"));
    }

    @GetMapping("/inspectii")
    @PreAuthorize("hasAnyRole('ADMIN', 'QUALITY')")
    @Operation(summary = "Listeaza inspectiile de calitate paginat (suporta paged=true pentru metadata)")
    public ResponseEntity<?> listeazaInspectii(
            @RequestParam(required = false) UUID furnizorId,
            @RequestParam(required = false) UUID inspectorId,
            @RequestParam(required = false) String stare,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false, defaultValue = "false") boolean paged) {
        List<InspectieListItemView> items = queryService.listeazaInspectii(furnizorId, inspectorId, stare, page, size);
        if (paged) {
            return ResponseEntity.ok(queryService.listeazaInspectiiPaged(furnizorId, inspectorId, stare, page, size));
        }
        return ResponseEntity.ok(items);
    }

    @GetMapping("/inspectii/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'QUALITY')")
    @Operation(summary = "Obtine detaliile unei inspectii")
    public ResponseEntity<InspectieListItemView> obtineDetaliiInspectie(@PathVariable UUID id) {
        return queryService.obtineDetaliiInspectie(id)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @GetMapping("/inspectori")
    @PreAuthorize("hasAnyRole('ADMIN', 'QUALITY')")
    @Operation(summary = "Listeaza inspectorii de calitate (suporta paged=true pentru metadata)")
    public ResponseEntity<?> listeazaInspectori(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size,
            @RequestParam(required = false, defaultValue = "false") boolean paged) {
        List<InspectorListItemView> items = queryService.listeazaInspectori();
        if (paged) {
            return ResponseEntity.ok(queryService.listeazaInspectoriPaged(page, size));
        }
        return ResponseEntity.ok(items);
    }

    @GetMapping("/ncr")
    @PreAuthorize("hasAnyRole('ADMIN', 'QUALITY')")
    @Operation(summary = "Listeaza rapoartele de non-conformitate paginat (suporta paged=true pentru metadata)")
    public ResponseEntity<?> listeazaNCR(
            @RequestParam(required = false) UUID furnizorId,
            @RequestParam(required = false) String stare,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false, defaultValue = "false") boolean paged) {
        List<NCRListItemView> items = queryService.listeazaNCR(furnizorId, stare, page, size);
        if (paged) {
            return ResponseEntity.ok(queryService.listeazaNCRPaged(furnizorId, stare, page, size));
        }
        return ResponseEntity.ok(items);
    }

    @GetMapping("/ncr/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'QUALITY')")
    @Operation(summary = "Obtine detaliile unui raport de non-conformitate")
    public ResponseEntity<NCRListItemView> obtineDetaliiNCR(@PathVariable UUID id) {
        return queryService.obtineDetaliiNCR(id)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }
}
