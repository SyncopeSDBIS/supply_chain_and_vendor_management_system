package ro.uaic.feaa.sdbis.supplychain.facturi.application;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import ro.uaic.feaa.sdbis.supplychain.facturi.api.event.PlataExecutataPublicEvent;
import ro.uaic.feaa.sdbis.supplychain.facturi.application.command.AprobaOrdinCommand;
import ro.uaic.feaa.sdbis.supplychain.facturi.application.command.ContabilizeazaNIRCommand;
import ro.uaic.feaa.sdbis.supplychain.facturi.application.command.ContestaFacturaCommand;
import ro.uaic.feaa.sdbis.supplychain.facturi.application.command.CreeazaOrdinPlataCommand;
import ro.uaic.feaa.sdbis.supplychain.facturi.application.command.GenereazaNIRCommand;
import ro.uaic.feaa.sdbis.supplychain.facturi.application.command.InregistreazaExecutiePlataCommand;
import ro.uaic.feaa.sdbis.supplychain.facturi.application.command.InregistreazaFacturaCommand;
import ro.uaic.feaa.sdbis.supplychain.facturi.application.command.ReconciliereCommand;
import ro.uaic.feaa.sdbis.supplychain.facturi.application.command.RespingereBancaCommand;
import ro.uaic.feaa.sdbis.supplychain.facturi.application.command.StorneazaNIRCommand;
import ro.uaic.feaa.sdbis.supplychain.facturi.application.command.TransmiteOrdinCommand;
import ro.uaic.feaa.sdbis.supplychain.facturi.domain.ComandaSummaryVO;
import ro.uaic.feaa.sdbis.supplychain.facturi.domain.FacturaFurnizor;
import ro.uaic.feaa.sdbis.supplychain.facturi.domain.FacturaRepo;
import ro.uaic.feaa.sdbis.supplychain.facturi.domain.FurnizoriBlocatiRepo;
import ro.uaic.feaa.sdbis.supplychain.facturi.domain.IBancaPlataProvider;
import ro.uaic.feaa.sdbis.supplychain.facturi.domain.IComenziAdapter;
import ro.uaic.feaa.sdbis.supplychain.facturi.domain.NIR;
import ro.uaic.feaa.sdbis.supplychain.facturi.domain.NIRRepo;
import ro.uaic.feaa.sdbis.supplychain.facturi.domain.OrdinPlata;
import ro.uaic.feaa.sdbis.supplychain.facturi.domain.OrdinPlataRepo;
import ro.uaic.feaa.sdbis.supplychain.facturi.domain.ReconciliereService;
import ro.uaic.feaa.sdbis.supplychain.facturi.domain.RezultatReconciliere;
import ro.uaic.feaa.sdbis.supplychain.facturi.domain.StareFactura;
import ro.uaic.feaa.sdbis.supplychain.facturi.domain.StareNIR;
import ro.uaic.feaa.sdbis.supplychain.facturi.domain.StareOrdinPlata;
import ro.uaic.feaa.sdbis.supplychain.facturi.domain.Suma;
import ro.uaic.feaa.sdbis.supplychain.facturi.domain.Toleranta;
import ro.uaic.feaa.sdbis.supplychain.facturi.domain.event.PlataExecutataEvent;
import ro.uaic.feaa.sdbis.supplychain.shared.IJurnalAudit;
import ro.uaic.feaa.sdbis.supplychain.shared.IdComanda;
import ro.uaic.feaa.sdbis.supplychain.shared.IdFurnizor;
import ro.uaic.feaa.sdbis.supplychain.shared.InboxRepo;
import ro.uaic.feaa.sdbis.supplychain.shared.OutboxRepo;
import ro.uaic.feaa.sdbis.supplychain.shared.annotation.ApplicationService;
import ro.uaic.feaa.sdbis.supplychain.shared.fx.ExchangeRateService;

import java.time.LocalDate;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Application Service orchestrating use cases for Invoicing, 3-Way Matching,
 * and Payment Authorization.
 * <p>
 * Manages invoice lifecycle transitions, Goods Receipt Note (NIR) accounting,
 * automated
 * tolerance-based reconciliation across multiple NIRs, and two-phase payment
 * execution with Stripe.
 * </p>
 */
@Service
@ApplicationService
public class FacturaApplicationService implements IFacturaWorkflowService {

    private final FacturaRepo facturaRepo;
    private final NIRRepo nirRepo;
    private final OrdinPlataRepo ordinRepo;
    private final FurnizoriBlocatiRepo furnizoriBlocatiRepo;
    private final OutboxRepo outboxRepo;
    private final InboxRepo inboxRepo;
    private final IComenziAdapter comenziAdapter;
    private final IJurnalAudit jurnalAudit;
    private final ReconciliereService reconciliereService;
    private final IBancaPlataProvider bancaProvider;
    private final TransactionTemplate transactionTemplate;
    private final ExchangeRateService exchangeRateService;

    public FacturaApplicationService(FacturaRepo facturaRepo,
            NIRRepo nirRepo,
            OrdinPlataRepo ordinRepo,
            FurnizoriBlocatiRepo furnizoriBlocatiRepo,
            OutboxRepo outboxRepo,
            InboxRepo inboxRepo,
            IComenziAdapter comenziAdapter,
            IJurnalAudit jurnalAudit,
            ReconciliereService reconciliereService,
            IBancaPlataProvider bancaProvider,
            TransactionTemplate transactionTemplate) {
        this(facturaRepo, nirRepo, ordinRepo, furnizoriBlocatiRepo, outboxRepo, inboxRepo,
                comenziAdapter, jurnalAudit, reconciliereService, bancaProvider, transactionTemplate, null);
    }

    @Autowired
    public FacturaApplicationService(FacturaRepo facturaRepo,
            NIRRepo nirRepo,
            OrdinPlataRepo ordinRepo,
            FurnizoriBlocatiRepo furnizoriBlocatiRepo,
            OutboxRepo outboxRepo,
            InboxRepo inboxRepo,
            IComenziAdapter comenziAdapter,
            IJurnalAudit jurnalAudit,
            ReconciliereService reconciliereService,
            IBancaPlataProvider bancaProvider,
            @Autowired(required = false) TransactionTemplate transactionTemplate,
            @Autowired(required = false) ExchangeRateService exchangeRateService) {
        this.facturaRepo = facturaRepo;
        this.nirRepo = nirRepo;
        this.ordinRepo = ordinRepo;
        this.furnizoriBlocatiRepo = furnizoriBlocatiRepo;
        this.outboxRepo = outboxRepo;
        this.inboxRepo = inboxRepo;
        this.comenziAdapter = comenziAdapter;
        this.jurnalAudit = jurnalAudit;
        this.reconciliereService = reconciliereService;
        this.bancaProvider = bancaProvider;
        this.transactionTemplate = transactionTemplate;
        this.exchangeRateService = exchangeRateService;
    }

    @Transactional
    public UUID inregistreazaFactura(InregistreazaFacturaCommand cmd) {
        UUID id = UUID.randomUUID();
        FacturaFurnizor f = new FacturaFurnizor(
                id, cmd.serie(), cmd.numar(), cmd.dataEmitere(), cmd.dataScadenta(),
                cmd.comandaId(), cmd.furnizorId(), cmd.linii(), cmd.moneda());
        facturaRepo.add(f);
        jurnalAudit.inregistreazaAcces("INREGISTREAZA_FACTURA", "Factura: " + cmd.serie() + " " + cmd.numar());
        return id;
    }

    @Transactional(rollbackFor = Exception.class)
    public void contestaFactura(UUID facturaId, String motiv) {
        contestaFacturaIntern(facturaId, motiv);
    }

    private void contestaFacturaIntern(UUID facturaId, String motiv) {
        FacturaFurnizor f = facturaRepo.findById(facturaId)
                .orElseThrow(() -> new NoSuchElementException("Factura nu a fost gasita: " + facturaId));
        f.contesta(motiv);
        facturaRepo.save(f);
        jurnalAudit.inregistreazaAcces("CONTESTA_FACTURA", "Factura: " + facturaId + " Motiv: " + motiv);
    }

    @Transactional
    public void actualizeazaFactura(UUID facturaId, LocalDate dataScadenta) {
        FacturaFurnizor f = facturaRepo.findById(facturaId)
                .orElseThrow(() -> new NoSuchElementException("Factura nu a fost gasita: " + facturaId));
        f.actualizeazaDateAdministrative(dataScadenta);
        facturaRepo.save(f);
        jurnalAudit.inregistreazaAcces("ACTUALIZEAZA_FACTURA", "Factura: " + facturaId);
    }

    @Transactional
    public void stergeFactura(UUID facturaId) {
        FacturaFurnizor f = facturaRepo.findById(facturaId)
                .orElseThrow(() -> new NoSuchElementException("Factura nu a fost gasita: " + facturaId));
        f.anuleaza();
        facturaRepo.delete(f);
        jurnalAudit.inregistreazaAcces("STERGE_FACTURA", "Factura: " + facturaId);
    }

    @Transactional
    public void anuleazaFactura(UUID facturaId, String motiv) {
        FacturaFurnizor f = facturaRepo.findById(facturaId)
                .orElseThrow(() -> new NoSuchElementException("Factura nu a fost gasita: " + facturaId));
        f.anuleaza();
        facturaRepo.save(f);
        jurnalAudit.inregistreazaAcces("ANULEAZA_FACTURA", "Factura " + facturaId + " anulata. Motiv: " + motiv);
    }

    @Transactional
    public void aprobaFacturaLaPlata(UUID facturaId) {
        FacturaFurnizor f = facturaRepo.findById(facturaId)
                .orElseThrow(() -> new NoSuchElementException("Factura nu a fost gasita: " + facturaId));
        f.aproba();
        facturaRepo.save(f);
        jurnalAudit.inregistreazaAcces("APROBA_FACTURA_PLATA", "Factura: " + f.getNumar());
    }

    @Transactional
    public void respingeFacturaLaPlata(UUID facturaId, String motiv) {
        FacturaFurnizor f = facturaRepo.findById(facturaId)
                .orElseThrow(() -> new NoSuchElementException("Factura nu a fost gasita: " + facturaId));
        f.blocheaza(motiv != null ? motiv : "Respinsa manual de la plata");
        facturaRepo.save(f);
        jurnalAudit.inregistreazaAcces("RESPINGE_FACTURA_PLATA", "Factura " + facturaId + " (" + f.getNumar() + ") respinsa. Motiv: " + motiv);
    }

    @Transactional
    public void genereazaNIR(GenereazaNIRCommand cmd) {
        if (nirRepo.existaNIRPentruEvent(cmd.eventSursaId())) {
            return;
        }

        NIR n = new NIR(UUID.randomUUID(), cmd.numarNIR(), cmd.comandaId(), cmd.eventSursaId(), cmd.dataReception(),
                cmd.linii());
        nirRepo.add(n);
        jurnalAudit.inregistreazaAcces("GENEREAZA_NIR", "NIR: " + cmd.numarNIR());
    }

    @Transactional
    public UUID inregistreazaNIRManual(GenereazaNIRCommand cmd) {
        UUID id = UUID.randomUUID();
        NIR n = new NIR(id, cmd.numarNIR(), cmd.comandaId(), cmd.eventSursaId(), cmd.dataReception(), cmd.linii());
        nirRepo.add(n);
        jurnalAudit.inregistreazaAcces("INREGISTREAZA_NIR_MANUAL", "NIR: " + cmd.numarNIR() + " (ID: " + id + ")");
        return id;
    }

    @Transactional(rollbackFor = Exception.class)
    public void contabilizeazaNIR(UUID nirId) {
        contabilizeazaNIRIntern(nirId);
    }

    private void contabilizeazaNIRIntern(UUID nirId) {
        NIR n = nirRepo.findById(nirId)
                .orElseThrow(() -> new NoSuchElementException("NIR nu a fost gasit: " + nirId));
        n.contabilizeaza();
        nirRepo.save(n);
        jurnalAudit.inregistreazaAcces("CONTABILIZEAZA_NIR", "NIR: " + nirId);
    }

    @Transactional(rollbackFor = Exception.class)
    public void storneazaNIR(UUID nirId, String motiv) {
        storneazaNIRIntern(nirId, motiv);
    }

    private void storneazaNIRIntern(UUID nirId, String motiv) {
        NIR n = nirRepo.findById(nirId)
                .orElseThrow(() -> new NoSuchElementException("NIR nu a fost gasit: " + nirId));
        n.storneaza(motiv);
        nirRepo.save(n);
        jurnalAudit.inregistreazaAcces("STORNEAZA_NIR", "NIR: " + nirId + " Motiv: " + motiv);
    }

    @Transactional
    public void reconcilieazaFactura(ReconciliereCommand cmd) {
        FacturaFurnizor f = facturaRepo.findById(cmd.facturaId())
                .orElseThrow(() -> new NoSuchElementException("Factura nu a fost gasita: " + cmd.facturaId()));

        List<NIR> listaNiruri = new ArrayList<>();
        if (cmd.nirIds() != null && !cmd.nirIds().isEmpty()) {
            for (UUID nid : cmd.nirIds()) {
                NIR n = nirRepo.findById(nid)
                        .orElseThrow(() -> new NoSuchElementException("NIR-ul nu a fost gasit: " + nid));
                if (!n.getComandaId().equals(f.getComandaId())) {
                    throw new IllegalArgumentException("NIR-ul " + nid + " nu apartine comenzii " + f.getComandaId());
                }
                listaNiruri.add(n);
            }
        } else if (cmd.nirId() != null) {
            NIR n = nirRepo.findById(cmd.nirId())
                    .orElseThrow(() -> new NoSuchElementException("NIR-ul nu a fost gasit: " + cmd.nirId()));
            if (!n.getComandaId().equals(f.getComandaId())) {
                throw new IllegalArgumentException(
                        "NIR-ul " + cmd.nirId() + " nu apartine comenzii " + f.getComandaId());
            }
            listaNiruri.add(n);
        } else {
            List<NIR> niruri = nirRepo.findByComandaId(f.getComandaId());
            if (niruri.isEmpty()) {
                throw new IllegalStateException("Nu exista niciun NIR generat pentru comanda " + f.getComandaId());
            }
            List<NIR> activeNiruri = niruri.stream()
                    .filter(n -> n.getStareNIR() != StareNIR.Reconciliat &&
                            n.getStareNIR() != StareNIR.Contabilizat &&
                            n.getStareNIR() != StareNIR.Stornat)
                    .toList();
            if (activeNiruri.isEmpty()) {
                listaNiruri.add(niruri.get(0));
            } else {
                listaNiruri.addAll(activeNiruri);
            }
        }

        // FIX TEST-01 & N+1 OPTIMIZATION: Protectie impotriva facturarii duplicate pe
        // acelasi NIR cu query extras in afara buclei
        List<FacturaFurnizor> facturiExistenteCached = null;
        for (NIR nir : listaNiruri) {
            if (nir.getStareNIR() == StareNIR.Reconciliat || nir.getStareNIR() == StareNIR.Contabilizat) {
                if (facturiExistenteCached == null) {
                    facturiExistenteCached = facturaRepo.findByComandaId(f.getComandaId());
                }
                List<FacturaFurnizor> facturiExistente = facturiExistenteCached;
                boolean hasActiveApprovedInvoice = facturiExistente.stream()
                        .anyMatch(fe -> !fe.getIdFactura().equals(f.getIdFactura()) &&
                                (fe.getStareFactura() == StareFactura.AprobataLaPlata ||
                                        fe.getStareFactura() == StareFactura.Platita ||
                                        fe.getStareFactura() == StareFactura.PartialPlatita));
                if (hasActiveApprovedInvoice) {
                    f.blocheaza("NIR-ul " + nir.getNumarNIR() + " a fost deja reconciliat si facturat.");
                    facturaRepo.save(f);
                    throw new IllegalStateException("Factura duplicata: NIR-ul pentru comanda " + f.getComandaId() +
                            " a fost deja reconciliat si aprobat anterior.");
                }
            }
        }

        ComandaSummaryVO comanda = comenziAdapter.obtineDateComanda(f.getComandaId());

        f.trimiteLaVerificare();
        for (NIR nir : listaNiruri) {
            nir.trimiteLaReconciliere();
        }

        RezultatReconciliere res = reconciliereService.reconciliaza(
                f, listaNiruri, comanda, Toleranta.standard(), exchangeRateService);

        if (res.aprobata()) {
            f.aproba();
            for (NIR nir : listaNiruri) {
                nir.reconciliaza();
            }
        } else {
            f.blocheaza(String.join("; ", res.diferente()));
            for (NIR nir : listaNiruri) {
                nir.marcheazaDiscrepante();
            }
        }

        facturaRepo.save(f);
        for (NIR nir : listaNiruri) {
            nirRepo.save(nir);
        }
        jurnalAudit.inregistreazaAcces("RECONCILIERE_FACTURA", "Factura: " + cmd.facturaId() + " -> "
                + (res.aprobata() ? "Aprobata" : "Blocata") + " (NIR-uri: " + listaNiruri.size() + ")");
    }

    @Transactional
    public UUID creeazaOrdinPlata(CreeazaOrdinPlataCommand cmd) {
        FacturaFurnizor f = facturaRepo.findByIdForUpdate(cmd.facturaId())
                .orElseThrow(() -> new NoSuchElementException("Factura nu a fost gasita: " + cmd.facturaId()));

        if (furnizoriBlocatiRepo.esteBlocat(f.getFurnizorId())) {
            throw new IllegalStateException("Furnizorul este blocat. Platile sunt oprite!");
        }

        java.math.BigDecimal ordineActive = ordinRepo.sumActivePendingOrdersByFactura(f.getIdFactura());
        Suma restDePlata = f.calculeazaRestDePlata();
        java.math.BigDecimal disponibil = restDePlata.getValoare().subtract(ordineActive);
        if (disponibil.compareTo(java.math.BigDecimal.ZERO) < 0) {
            disponibil = java.math.BigDecimal.ZERO;
        }
        if (cmd.suma().getValoare().compareTo(disponibil) > 0) {
            throw new IllegalStateException("Suma ordinului (" + cmd.suma().getValoare()
                    + ") depaseste soldul disponibil (" + disponibil + ") dupa deducerea ordinelor in curs (" + ordineActive + ").");
        }

        OrdinPlata ordin = f.creeazaOrdinPlata(cmd.suma(), cmd.creatDe());
        ordinRepo.add(ordin);
        jurnalAudit.inregistreazaAcces("CREEAZA_ORDIN_PLATA", "Ordin: " + ordin.getIdOrdin() + " suma: " + cmd.suma());
        return ordin.getIdOrdin();
    }

    @Transactional(rollbackFor = Exception.class)
    public void contestaFactura(ContestaFacturaCommand cmd) {
        contestaFacturaIntern(cmd.facturaId(), cmd.motiv());
    }

    @Transactional(rollbackFor = Exception.class)
    public void contabilizeazaNIR(ContabilizeazaNIRCommand cmd) {
        contabilizeazaNIRIntern(cmd.nirId());
    }

    @Transactional(rollbackFor = Exception.class)
    public void storneazaNIR(StorneazaNIRCommand cmd) {
        storneazaNIRIntern(cmd.nirId(), cmd.motiv());
    }

    @Transactional(rollbackFor = Exception.class)
    public void aprobaOrdin(UUID ordinSauFacturaId, UUID aprobatorId) {
        aprobaOrdinIntern(ordinSauFacturaId, aprobatorId);
    }

    private void aprobaOrdinIntern(UUID ordinSauFacturaId, UUID aprobatorId) {
        OrdinPlata ordin = ordinRepo.findById(ordinSauFacturaId)
                .or(() -> {
                    List<OrdinPlata> list = ordinRepo.findOrdinePlata(ordinSauFacturaId, null, 0, 1);
                    return list.isEmpty() ? Optional.empty() : Optional.of(list.get(0));
                })
                .orElseThrow(
                        () -> new NoSuchElementException("Ordinul sau factura nu a fost gasita: " + ordinSauFacturaId));
        ordin.aproba(aprobatorId);
        ordinRepo.save(ordin);
    }

    @Transactional(rollbackFor = Exception.class)
    public void aprobaOrdin(AprobaOrdinCommand cmd) {
        aprobaOrdinIntern(cmd.ordinId(), cmd.aprobatorId());
    }

    public void transmiteOrdin(TransmiteOrdinCommand cmd) {
        AtomicBoolean furnizorBlocat = new AtomicBoolean(false);
        // Step 1 (Short transaction): validation, approval <=10k, and marking
        // 'transmiteLaBanca'
        OrdinPlata ordin = (transactionTemplate != null)
                ? transactionTemplate.execute(status -> pregatesteSiMarcheazaTransmitere(cmd, furnizorBlocat))
                : pregatesteSiMarcheazaTransmitere(cmd, furnizorBlocat);

        if (furnizorBlocat.get()) {
            throw new IllegalStateException("Furnizorul este blocat. Ordinul a fost anulat!");
        }

        // Step 2 (NON-TRANSACTIONAL in production): HikariCP JDBC connection released
        // back to pool during external Stripe call!
        boolean transmis = bancaProvider.transmiteOrdinPlata(ordin, cmd.ibanFurnizor());
        String referintaBancara = ordin.getReferintaBancara();

        // Step 3 (Short transaction): Persist gateway outcome (referintaBancara on success, RespinsDeBanca on failure)
        if (transactionTemplate != null) {
            transactionTemplate.executeWithoutResult(status -> {
                OrdinPlata o = ordinRepo.findById(cmd.ordinId()).orElse(ordin);
                if (transmis) {
                    if (referintaBancara != null && !referintaBancara.isBlank()) {
                        o.ataseazaReferintaBancara(referintaBancara);
                    }
                    ordinRepo.save(o);
                } else {
                    o.respingeDeBanca("Eroare transmitere gateway bancar");
                    ordinRepo.save(o);
                }
            });
        } else {
            if (transmis) {
                if (referintaBancara != null && !referintaBancara.isBlank()) {
                    ordin.ataseazaReferintaBancara(referintaBancara);
                }
                ordinRepo.save(ordin);
            } else {
                ordin.respingeDeBanca("Eroare transmitere gateway bancar");
                ordinRepo.save(ordin);
            }
        }
    }

    private OrdinPlata pregatesteSiMarcheazaTransmitere(TransmiteOrdinCommand cmd, AtomicBoolean furnizorBlocat) {
        OrdinPlata ordin = ordinRepo.findById(cmd.ordinId())
                .orElseThrow(() -> new NoSuchElementException("Ordinul nu a fost gasit: " + cmd.ordinId()));

        FacturaFurnizor f = facturaRepo.findByIdForUpdate(ordin.getFacturaId())
                .orElseThrow(() -> new NoSuchElementException("Factura nu a fost gasita: " + ordin.getFacturaId()));

        if (furnizoriBlocatiRepo.esteBlocat(f.getFurnizorId())) {
            ordin.anuleaza();
            ordinRepo.save(ordin);
            furnizorBlocat.set(true);
            return ordin;
        }

        // FIX DOM-CRIT-01: Strict Four-Eyes Principle (Segregation of Duties - SoD).
        // The approving/transmitting officer CANNOT be the same person who created the payment order.
        // Approval threshold is canonical 10,000 EUR converted into the payment order's currency via live FX.
        Suma prag10k = resolveApprovalThreshold(ordin.getSuma().getMoneda());
        if (ordin.getStareOrdin() == StareOrdinPlata.Creat && !ordin.getSuma().esteMaiMareDecat(prag10k)) {
            UUID ofiterId = cmd.ofiterId();
            if (ofiterId == null) {
                org.springframework.security.core.Authentication auth = org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
                if (auth != null && auth.isAuthenticated() && !"anonymousUser".equals(auth.getPrincipal())) {
                    String name = auth.getName();
                    if (name != null && !name.isBlank()) {
                        try {
                            ofiterId = UUID.fromString(name);
                        } catch (IllegalArgumentException ignored) {
                            ofiterId = UUID.nameUUIDFromBytes(name.getBytes(java.nio.charset.StandardCharsets.UTF_8));
                        }
                    }
                }
            }
            if (ofiterId == null) {
                throw new org.springframework.security.access.AccessDeniedException(
                        "Autentificare obligatorie pentru aprobarea si transmiterea ordinului de plata (Four-Eyes Principle).");
            }
            if (ofiterId.equals(ordin.getCreatDe())) {
                throw new IllegalStateException("Four-Eyes Principle: Aprobatorul (" + ofiterId
                        + ") trebuie sa fie diferit de creatorul ordinului (" + ordin.getCreatDe() + ")");
            }
            ordin.aproba(ofiterId);
        }

        ordin.transmiteLaBanca(prag10k);
        ordinRepo.save(ordin);
        return ordin;
    }

    private Suma resolveApprovalThreshold(java.util.Currency targetCurrency) {
        if (targetCurrency == null) {
            return OrdinPlata.PRAG_APROBARE_DEFAULT;
        }
        String code = targetCurrency.getCurrencyCode();
        if ("EUR".equalsIgnoreCase(code) || exchangeRateService == null) {
            return Suma.of(OrdinPlata.PRAG_APROBARE_DEFAULT.getValoare(), code);
        }
        java.math.BigDecimal converted = exchangeRateService.convert(
                OrdinPlata.PRAG_APROBARE_DEFAULT.getValoare(), "EUR", code);
        return new Suma(converted, targetCurrency);
    }

    @Transactional(rollbackFor = Exception.class)
    public void inregistreazaExecutiePlata(UUID ordinId) {
        executaPlataIntern(ordinId, null, null, false);
    }

    @Transactional(rollbackFor = Exception.class)
    public void inregistreazaExecutiePlata(UUID ordinId, Long stripeAmountMinorUnits, String stripeCurrency) {
        executaPlataIntern(ordinId, stripeAmountMinorUnits, stripeCurrency, true);
    }

    private void executaPlataIntern(UUID ordinId, Long stripeAmountMinorUnits, String stripeCurrency, boolean validateAmountAndCurrency) {
        OrdinPlata ordin = ordinRepo.findById(ordinId)
                .orElseThrow(() -> new NoSuchElementException("Ordinul nu a fost gasit: " + ordinId));
        if (ordin.getStareOrdin() == StareOrdinPlata.Executat) {
            jurnalAudit.inregistreazaAcces("EXECUTIE_PLATA_DUPLICAT",
                    "Ordin: " + ordinId + " deja executat. Apel duplicat ignorat (idempotenta).");
            return;
        }

        if (validateAmountAndCurrency) {
            if (stripeAmountMinorUnits == null || stripeCurrency == null || stripeCurrency.isBlank()) {
                throw new IllegalArgumentException("Webhook-ul Stripe nu contine suma sau moneda valida pentru ordinul " + ordinId);
            }
            java.util.Currency expectedCurrency = ordin.getSuma().getMoneda();
            if (!expectedCurrency.getCurrencyCode().equalsIgnoreCase(stripeCurrency.trim())) {
                throw new IllegalArgumentException("Moneda din webhook Stripe (" + stripeCurrency
                        + ") nu corespunde monedei ordinului (" + expectedCurrency.getCurrencyCode() + ")");
            }
            int fractionDigits = Math.max(0, expectedCurrency.getDefaultFractionDigits());
            long expectedMinorUnits = ordin.getSuma().getValoare()
                    .movePointRight(fractionDigits)
                    .setScale(0, java.math.RoundingMode.HALF_UP)
                    .longValueExact();
            if (stripeAmountMinorUnits.longValue() != expectedMinorUnits) {
                throw new IllegalArgumentException("Suma din webhook Stripe (" + stripeAmountMinorUnits
                        + ") nu corespunde sumei ordinului (" + expectedMinorUnits + ")");
            }
        }

        PlataExecutataEvent event = ordin.inregistreazaExecutie();
        ordinRepo.save(ordin);

        FacturaFurnizor f = facturaRepo.findByIdForUpdate(ordin.getFacturaId())
                .orElseThrow(() -> new NoSuchElementException("Factura nu a fost gasita: " + ordin.getFacturaId()));
        f.inregistreazaPlata(ordin.getSuma());
        facturaRepo.save(f);

        outboxRepo.saveEvent(event);
        outboxRepo.saveEvent(new PlataExecutataPublicEvent(
                UUID.randomUUID(),
                event.occurredOn(),
                event.ordinId(),
                ordin.getFacturaId(),
                event.suma().getValoare(),
                event.suma().getMoneda().getCurrencyCode()));
        jurnalAudit.inregistreazaAcces("EXECUTIE_PLATA", "Ordin: " + ordinId + " executat cu succes");
    }

    @Transactional(rollbackFor = Exception.class)
    public void inregistreazaExecutiePlata(InregistreazaExecutiePlataCommand cmd) {
        executaPlataIntern(cmd.ordinId(), null, null, false);
    }

    @Transactional(rollbackFor = Exception.class)
    public void respingeDeBanca(RespingereBancaCommand cmd) {
        OrdinPlata ordin = ordinRepo.findById(cmd.ordinId())
                .orElseThrow(() -> new NoSuchElementException("Ordinul nu a fost gasit: " + cmd.ordinId()));
        if (ordin.getStareOrdin() == StareOrdinPlata.RespinsDeBanca) {
            jurnalAudit.inregistreazaAcces("RESPINGERE_BANCA_DUPLICAT",
                    "Ordin: " + cmd.ordinId() + " deja respins. Apel duplicat ignorat.");
            return;
        }
        ordin.respingeDeBanca(cmd.motiv());
        ordinRepo.save(ordin);
        jurnalAudit.inregistreazaAcces("RESPINGERE_BANCA", "Ordin: " + cmd.ordinId() + " motiv: " + cmd.motiv());
    }

    @Transactional
    public void blocheazaFacturiComandaAnulata(IdComanda comandaId) {
        List<FacturaFurnizor> facturi = facturaRepo.findByComandaId(comandaId);
        for (FacturaFurnizor f : facturi) {
            f.anuleaza();
            facturaRepo.save(f);
        }
        jurnalAudit.inregistreazaAcces("ANULARE_FACTURI_COMANDA_ANULATA",
                "Comanda: " + comandaId.getValue() + " (facturi anulate: " + facturi.size() + ")");
    }

    @Transactional
    public void blocheazaPlatiFurnizor(IdFurnizor furnizorId) {
        furnizoriBlocatiRepo.adauga(furnizorId);
        jurnalAudit.inregistreazaAcces("BLOCARE_PLATI_FURNIZOR", "Furnizor: " + furnizorId);
    }

    @Override
    @Transactional
    public void inregistreazaPlataFactura(UUID facturaId, Suma suma) {
        FacturaFurnizor f = facturaRepo.findById(facturaId)
                .orElseThrow(() -> new NoSuchElementException("Factura nu a fost gasita: " + facturaId));
        f.inregistreazaPlata(suma);
        facturaRepo.save(f);
        jurnalAudit.inregistreazaAcces("INREGISTREAZA_PLATA_FACTURA", "Factura: " + facturaId + " suma: " + suma);
    }

    @Transactional
    public void rezolvaContestatieFactura(UUID facturaId, String motiv) {
        FacturaFurnizor f = facturaRepo.findById(facturaId)
                .orElseThrow(() -> new NoSuchElementException("Factura nu a fost gasita: " + facturaId));
        f.trimiteLaVerificare();
        facturaRepo.save(f);
        jurnalAudit.inregistreazaAcces("REZOLVA_CONTESTATIE_FACTURA",
                "Factura: " + facturaId + " Motiv: " + (motiv != null ? motiv : "Dispute resolved"));
    }

    @Transactional
    public void aprobaFacturaCuOverride(UUID facturaId, String motiv) {
        FacturaFurnizor f = facturaRepo.findById(facturaId)
                .orElseThrow(() -> new NoSuchElementException("Factura nu a fost gasita: " + facturaId));
        f.aprobaCuOverride(motiv);
        facturaRepo.save(f);
        jurnalAudit.inregistreazaAcces("APROBARE_FACTURA_OVERRIDE",
                "Factura: " + facturaId + " Variance Override Motiv: " + motiv);
    }

    @Transactional
    public void anuleazaOrdinPlata(UUID ordinId, String motiv) {
        OrdinPlata ordin = ordinRepo.findById(ordinId)
                .orElseThrow(() -> new NoSuchElementException("Ordinul de plata nu a fost gasit: " + ordinId));
        ordin.anuleaza();
        ordinRepo.save(ordin);
        jurnalAudit.inregistreazaAcces("ANULEAZA_ORDIN_PLATA",
                "Ordin: " + ordinId + " Motiv: " + (motiv != null ? motiv : "Cancelled by user"));
    }
}
