package ro.uaic.feaa.sdbis.supplychain.integration;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import ro.uaic.feaa.sdbis.supplychain.calitate.domain.*;
import ro.uaic.feaa.sdbis.supplychain.comenzi.api.event.*;
import ro.uaic.feaa.sdbis.supplychain.comenzi.application.ComandaApplicationService;
import ro.uaic.feaa.sdbis.supplychain.comenzi.application.command.*;
import ro.uaic.feaa.sdbis.supplychain.comenzi.domain.*;
import ro.uaic.feaa.sdbis.supplychain.comenzi.domain.policy.PoliticaAprobareComanda.NivelAprobare;
import ro.uaic.feaa.sdbis.supplychain.notificari.NotificariDispatcherService;
import ro.uaic.feaa.sdbis.supplychain.shared.*;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
    "security.allow-anonymous-fallback=true",
    "security.mock-headers.enabled=true"
})
@DisplayName("Comprehensive Verification: 14/14 Purchase Order Lifecycle Remediations")
public class LifecycleRemediationComprehensiveTest {

    @Autowired
    private ComandaApplicationService comandaAppService;

    @Autowired
    private ComandaRepo comandaRepo;

    @Autowired
    private FurnizorRepo furnizorRepo;

    @Autowired
    private NotificariDispatcherService notificariDispatcher;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @org.junit.jupiter.api.BeforeEach
    void setUpAdminContext() {
        org.springframework.security.core.context.SecurityContextHolder.getContext().setAuthentication(
                new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(
                        UUID.randomUUID().toString(), null,
                        List.of(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_ADMIN")))
        );
    }

    @org.junit.jupiter.api.AfterEach
    void tearDownAdminContext() {
        org.springframework.security.core.context.SecurityContextHolder.clearContext();
    }

    private IdFurnizor creeazaFurnizorAprobat() {
        IdFurnizor furnizorId = IdFurnizor.random();
        Furnizor f = new Furnizor(
                furnizorId,
                "RO" + System.currentTimeMillis(),
                "Furnizor Test Remediere SRL",
                null,
                Set.of(new Email("test@furnizor.ro")),
                new Iban("RO98BTRL0000000000000088"),
                Set.of("MAT-01"),
                null
        );
        f.trimiteLaEvaluare();
        f.aproba();
        transactionTemplate.executeWithoutResult(s -> furnizorRepo.add(f));
        return furnizorId;
    }

    private IdComanda creeazaComanda(IdFurnizor fId, double cantitate, double pret) {
        LinieComanda linie = new LinieComanda(
                CodMaterial.of("MAT-01"),
                Cantitate.of(cantitate, "BUC"),
                PretUnitar.of(pret, "RON")
        );
        CreeazaComandaCommand cmd = new CreeazaComandaCommand(
                "CMD-REM-" + UUID.randomUUID().toString().substring(0, 8),
                fId,
                UUID.randomUUID(),
                LocalDate.now(),
                LocalDate.now().plusDays(14),
                "Depozit Iasi",
                List.of(linie)
        );
        return comandaAppService.creeazaComanda(cmd);
    }

    @Test
    @DisplayName("Finding 1: Approval Workflow Advances Aggregate State to Aprobat and Persists Audit Metadata")
    void testFinding1_ApprovalAdvancesStateToAprobat() {
        IdFurnizor fId = creeazaFurnizorAprobat();
        IdComanda cId = creeazaComanda(fId, 50.0, 100.0); // 5,000 RON -> RESPONSABIL_ACHIZITII

        ComandaAprovizionare comandaInainte = comandaRepo.findById(cId).orElseThrow();
        assertEquals(StareComanda.Solicitat, comandaInainte.getStareComanda());

        // Approval with RESPONSABIL_ACHIZITII authority for 5,000 RON order
        org.springframework.security.core.context.SecurityContextHolder.getContext().setAuthentication(
                new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(
                        UUID.randomUUID().toString(), null,
                        List.of(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_PROCUREMENT")))
        );
        comandaAppService.valideazaSiAproba(cId);
        setUpAdminContext();

        ComandaAprovizionare comandaDupa = comandaRepo.findById(cId).orElseThrow();
        assertEquals(StareComanda.Aprobat, comandaDupa.getStareComanda(), "Starea trebuie sa fie Aprobat!");
        assertNotNull(comandaDupa.getDataAprobare(), "Data aprobarii trebuie sa fie persistata!");
        assertEquals("MANAGER_DEPARTAMENT", comandaDupa.getNivelAprobare());

        // Duplicate approval must throw exception (negative idempotency)
        assertThrows(IllegalStateException.class, () -> comandaAppService.valideazaSiAproba(cId),
                "O comanda deja aprobata nu mai poate fi aprobata inca o data!");
    }

    @Test
    @DisplayName("Finding 2: Approval Bypass via Direct Confirmation is Strictly Blocked")
    void testFinding2_ApprovalBypassBlocked() {
        IdFurnizor fId = creeazaFurnizorAprobat();
        IdComanda cId = creeazaComanda(fId, 20.0, 50.0);

        // Attempted confirmation directly from Solicitat -> Must fail!
        assertThrows(IllegalStateException.class, () ->
                comandaAppService.confirmaComanda(new ConfirmaComandaCommand(cId, LocalDate.now().plusDays(5))),
                "Comanda neaprobata nu poate fi confirmata direct de furnizor!");

        // After approval -> Confirmation succeeds
        comandaAppService.valideazaSiAproba(cId);
        assertDoesNotThrow(() ->
                comandaAppService.confirmaComanda(new ConfirmaComandaCommand(cId, LocalDate.now().plusDays(5))));

        ComandaAprovizionare c = comandaRepo.findById(cId).orElseThrow();
        assertEquals(StareComanda.Confirmat, c.getStareComanda());
    }

    @Test
    @DisplayName("Finding 3: Approval and Closure Operations Exposed in Presentation Layer (REST)")
    void testFinding3_ApprovalAndClosureExposedInRest() throws Exception {
        IdFurnizor fId = creeazaFurnizorAprobat();
        IdComanda cId = creeazaComanda(fId, 10.0, 100.0);

        // POST /api/comenzi/{id}/aprobare
        mockMvc.perform(post("/api/comenzi/" + cId.getValue() + "/aprobare")
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk());

        ComandaAprovizionare c = comandaRepo.findById(cId).orElseThrow();
        assertEquals(StareComanda.Aprobat, c.getStareComanda());

        // Restore authenticated context after MockMvc filter cleared SecurityContextHolder
        setUpAdminContext();

        // Confirmation, Delivery, and Reception to transition to Receptionat
        comandaAppService.confirmaComanda(new ConfirmaComandaCommand(cId, LocalDate.now().plusDays(5)));
        IdLot lotId = comandaAppService.planificaLot(cId, "LOT-REST", CodMaterial.of("MAT-01"), Cantitate.of(10.0, "BUC"), LocalDate.now(), LocalDate.now().plusYears(1));
        comandaAppService.inregistreazaExpediere(new InregistreazaExpediereCommand(cId, "FAN", "AWB-REST", Set.of(lotId)));
        comandaAppService.inregistreazaReceptie(new InregistreazaReceptieCommand(cId, lotId, Cantitate.of(10.0, "BUC")));

        // POST /api/comenzi/{id}/inchidere
        mockMvc.perform(post("/api/comenzi/" + cId.getValue() + "/inchidere")
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk());

        ComandaAprovizionare cInchisa = comandaRepo.findById(cId).orElseThrow();
        assertEquals(StareComanda.Inchis, cInchisa.getStareComanda());
    }

    @Test
    @DisplayName("Finding 4: Missing Terminal State 'Inchis' (Reconciliation & Closure)")
    void testFinding4_TerminalStateInchis() {
        IdFurnizor fId = creeazaFurnizorAprobat();
        IdComanda cId = creeazaComanda(fId, 10.0, 100.0);

        comandaAppService.valideazaSiAproba(cId);
        comandaAppService.confirmaComanda(new ConfirmaComandaCommand(cId, LocalDate.now().plusDays(5)));

        IdLot lotId = comandaAppService.planificaLot(cId, "LOT-INCHIS", CodMaterial.of("MAT-01"), Cantitate.of(10.0, "BUC"), LocalDate.now(), LocalDate.now().plusYears(1));
        comandaAppService.inregistreazaExpediere(new InregistreazaExpediereCommand(cId, "FAN", "AWB-INCHIS", Set.of(lotId)));
        comandaAppService.inregistreazaReceptie(new InregistreazaReceptieCommand(cId, lotId, Cantitate.of(10.0, "BUC")));

        ComandaAprovizionare cReceptionata = comandaRepo.findById(cId).orElseThrow();
        assertEquals(StareComanda.Receptionat, cReceptionata.getStareComanda());

        // Close order
        comandaAppService.inchideComanda(cId);

        ComandaAprovizionare cInchisa = comandaRepo.findById(cId).orElseThrow();
        assertEquals(StareComanda.Inchis, cInchisa.getStareComanda());
        assertNotNull(cInchisa.getDataInchidere());

        // Attempted cancellation of closed order -> Must be rejected
        assertThrows(IllegalStateException.class, () ->
                comandaAppService.anuleazaComanda(new AnuleazaComandaCommand(cId)));
    }

    @Test
    @DisplayName("Finding 5: Quality Rejection Synchronizes Aggregate State (PO Demoted from Receptionat)")
    void testFinding5_QualityFeedbackSynchronized() {
        IdFurnizor fId = creeazaFurnizorAprobat();
        IdComanda cId = creeazaComanda(fId, 50.0, 100.0);

        comandaAppService.valideazaSiAproba(cId);
        comandaAppService.confirmaComanda(new ConfirmaComandaCommand(cId, LocalDate.now().plusDays(5)));

        IdLot lotId = comandaAppService.planificaLot(cId, "LOT-QA-1", CodMaterial.of("MAT-01"), Cantitate.of(50.0, "BUC"), LocalDate.now(), LocalDate.now().plusYears(1));
        comandaAppService.inregistreazaExpediere(new InregistreazaExpediereCommand(cId, "FAN", "AWB-QA-1", Set.of(lotId)));
        comandaAppService.inregistreazaReceptie(new InregistreazaReceptieCommand(cId, lotId, Cantitate.of(50.0, "BUC")));

        ComandaAprovizionare c = comandaRepo.findById(cId).orElseThrow();
        assertEquals(StareComanda.Receptionat, c.getStareComanda());

        // Inspectia AQL respinge lotul ca Neconform
        comandaAppService.aplicaVerdictInspectie(cId, lotId, RezultatCalitateLot.Neconform);

        transactionTemplate.executeWithoutResult(status -> {
            ComandaAprovizionare cDupaRespingere = comandaRepo.findById(cId).orElseThrow();
            // Useful received quantity became 0 -> Order is no longer fully covered and downgraded to ReceptionatPartial
            assertFalse(cDupaRespingere.esteAcoperitaIntegral());
            assertEquals(StareComanda.ReceptionatPartial, cDupaRespingere.getStareComanda(),
                    "Starea comenzii trebuie sa reflecte neconformitatea si retrogradarea din Receptionat!");
        });
    }

    private boolean awaitNotification(UUID entitateId, String tipAlerta) {
        for (int i = 0; i < 40; i++) {
            boolean found = notificariDispatcher.getNotificariPentruEntitate(entitateId).stream()
                    .anyMatch(n -> tipAlerta.equals(n.tipAlerta()));
            if (found) return true;
            try { Thread.sleep(50); } catch (InterruptedException ignored) {}
        }
        return false;
    }

    @Test
    @DisplayName("Findings 6 & 7: Dead Events (ComandaCreata & ComandaAprobata) are Consumed by Notificari Subsystem")
    void testFindings6And7_DeadEventsConsumed() {
        notificariDispatcher.stergeIstoric();
        IdFurnizor fId = creeazaFurnizorAprobat();
        IdComanda cId = creeazaComanda(fId, 10.0, 200.0);

        // Verificare consum ComandaCreataPublicEvent (asincron)
        assertTrue(awaitNotification(cId.getValue(), "COM_COMANDA_CREATA"),
                "ComandaCreataPublicEvent trebuie sa fie consumat si inregistrat in Notificari!");

        // Approve order
        comandaAppService.valideazaSiAproba(cId);

        // Verificare consum ComandaAprobataPublicEvent (asincron)
        assertTrue(awaitNotification(cId.getValue(), "COM_COMANDA_APROBATA"),
                "ComandaAprobataPublicEvent trebuie sa fie consumat si inregistrat in Notificari!");
    }

    @Test
    @DisplayName("Findings 8 to 13: Missing Events Emitted and Consumed with Business Effects")
    void testFindings8To13_MissingEventsLifecycle() {
        notificariDispatcher.stergeIstoric();
        IdFurnizor fId = creeazaFurnizorAprobat();
        IdComanda cId = creeazaComanda(fId, 40.0, 100.0);

        comandaAppService.valideazaSiAproba(cId);

        // Finding 8: ComandaConfirmataPublicEvent
        comandaAppService.confirmaComanda(new ConfirmaComandaCommand(cId, LocalDate.now().plusDays(7)));
        assertTrue(awaitNotification(cId.getValue(), "COM_COMANDA_CONFIRMATA"),
                "ComandaConfirmataEvent trebuie sa fie emis si consumat!");

        // Finding 10: ComandaExpediataPublicEvent
        IdLot lotId = comandaAppService.planificaLot(cId, "LOT-EV-1", CodMaterial.of("MAT-01"), Cantitate.of(40.0, "BUC"), LocalDate.now(), LocalDate.now().plusYears(1));
        comandaAppService.inregistreazaExpediere(new InregistreazaExpediereCommand(cId, "DHL", "AWB-EV-1", Set.of(lotId)));
        assertTrue(awaitNotification(cId.getValue(), "COM_COMANDA_EXPEDIATA"),
                "ComandaExpediataEvent trebuie sa fie emis si consumat!");

        // Reception
        comandaAppService.inregistreazaReceptie(new InregistreazaReceptieCommand(cId, lotId, Cantitate.of(40.0, "BUC")));

        // Finding 11: LotCarantinatPublicEvent
        comandaAppService.plaseazaLotInCarantina(cId, lotId);
        assertTrue(awaitNotification(lotId.getValue(), "COM_LOT_CARANTINAT"),
                "LotCarantinatEvent trebuie sa fie emis si consumat!");

        // Finding 12: LotRespinsPublicEvent
        comandaAppService.aplicaVerdictInspectie(cId, lotId, RezultatCalitateLot.Neconform);
        assertTrue(awaitNotification(lotId.getValue(), "COM_LOT_RESPINS"),
                "LotRespinsEvent trebuie sa fie emis si consumat!");

        // Finding 13: LotReturnatPublicEvent
        comandaAppService.returneazaLotFurnizorului(cId, lotId);
        assertTrue(awaitNotification(lotId.getValue(), "COM_LOT_RETURNAT"),
                "LotReturnatEvent trebuie sa fie emis si consumat!");

        // Finding 9: ComandaRefuzataPublicEvent (on new order)
        IdComanda cIdRefuz = creeazaComanda(fId, 10.0, 50.0);
        comandaAppService.refuzaComanda(cIdRefuz);
        assertTrue(awaitNotification(cIdRefuz.getValue(), "COM_COMANDA_REFUZATA"),
                "ComandaRefuzataEvent trebuie sa fie emis si consumat!");
    }

    @Test
    @DisplayName("Finding 14: Approval Policy Runtime Authorization Enforced by Thresholds")
    void testFinding14_ApprovalPolicyEnforcedAtRuntime() {
        IdFurnizor fId = creeazaFurnizorAprobat();

        // Order of 75,000 RON (> 50,000 RON -> Required level: DIRECTOR_GENERAL)
        IdComanda cIdMare = creeazaComanda(fId, 750.0, 100.0);

        // Purchasing Officer attempts approval -> FAILURE with SecurityException
        assertThrows(SecurityException.class, () ->
                comandaAppService.valideazaSiAproba(cIdMare, UUID.randomUUID(), NivelAprobare.RESPONSABIL_ACHIZITII),
                "Responsabil Achizitii nu are voie sa aprobe comenzi > 50,000 RON!");

        // Department Manager attempts approval -> FAILURE with SecurityException
        assertThrows(SecurityException.class, () ->
                comandaAppService.valideazaSiAproba(cIdMare, UUID.randomUUID(), NivelAprobare.MANAGER_DEPARTAMENT),
                "Manager Departament nu are voie sa aprobe comenzi > 50,000 RON!");

        // General Manager attempts approval -> SUCCESS
        assertDoesNotThrow(() ->
                comandaAppService.valideazaSiAproba(cIdMare, UUID.randomUUID(), NivelAprobare.DIRECTOR_GENERAL));

        ComandaAprovizionare c = comandaRepo.findById(cIdMare).orElseThrow();
        assertEquals(StareComanda.Aprobat, c.getStareComanda());
        assertEquals("DIRECTOR_GENERAL", c.getNivelAprobare());
    }
}
