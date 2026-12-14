package ro.uaic.feaa.sdbis.supplychain.integration;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.annotation.Transactional;
import ro.uaic.feaa.sdbis.supplychain.facturi.application.FacturaApplicationService;
import ro.uaic.feaa.sdbis.supplychain.facturi.application.command.CreeazaOrdinPlataCommand;
import ro.uaic.feaa.sdbis.supplychain.facturi.application.command.TransmiteOrdinCommand;
import ro.uaic.feaa.sdbis.supplychain.facturi.domain.*;
import ro.uaic.feaa.sdbis.supplychain.shared.CodMaterial;
import ro.uaic.feaa.sdbis.supplychain.shared.IdComanda;
import ro.uaic.feaa.sdbis.supplychain.shared.IdFurnizor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collections;
import java.util.Currency;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@Transactional
@DisplayName("Financial Integrity - Four-Eyes Principle (SoD) Enforcement Tests (FIX DOM-CRIT-01)")
public class FourEyesPrincipleTest {

    @Autowired
    private FacturaApplicationService facturaAppService;

    @Autowired
    private FacturaRepo facturaRepo;

    @Autowired
    private OrdinPlataRepo ordinRepo;

    private FacturaFurnizor creeazaFacturaAprobata(double valoare, Currency moneda, IdFurnizor furnizorId) {
        UUID id = UUID.randomUUID();
        LinieFactura linie = new LinieFactura(
                CodMaterial.of("MAT-SOD-01"),
                BigDecimal.ONE,
                "BUC",
                Suma.of(valoare, moneda.getCurrencyCode()),
                BigDecimal.valueOf(0.19)
        );
        FacturaFurnizor f = new FacturaFurnizor(
                id, "FACT-SOD-01", "8801", LocalDate.now(), LocalDate.now().plusDays(30),
                IdComanda.of(UUID.randomUUID()), furnizorId,
                Collections.singletonList(linie), moneda
        );
        f.trimiteLaVerificare();
        f.aproba();
        facturaRepo.add(f);
        return f;
    }

    @Test
    @DisplayName("DOM-CRIT-01: Auto-aprobarea de catre acelasi utilizator este strict blocata (Four-Eyes Principle)")
    void testSelfApprovalRejected() {
        UUID creatorId = UUID.randomUUID();
        FacturaFurnizor f = creeazaFacturaAprobata(5000.0, Currency.getInstance("EUR"), IdFurnizor.of(UUID.randomUUID()));

        UUID ordinId = facturaAppService.creeazaOrdinPlata(new CreeazaOrdinPlataCommand(f.getIdFactura(), Suma.of(5000.0, "EUR"), creatorId));
        assertNotNull(ordinId);

        // Acelasi utilizator incearca sa transmita si sa auto-aprobe ordinul
        TransmiteOrdinCommand cmd = new TransmiteOrdinCommand(ordinId, "RO99BTRL0000000000000001", creatorId);

        IllegalStateException ex = assertThrows(IllegalStateException.class, () -> {
            facturaAppService.transmiteOrdin(cmd);
        });

        assertTrue(ex.getMessage().contains("Four-Eyes Principle") || ex.getMessage().contains("Aprobatorul"),
                "Exceptia trebuie sa mentioneze incalcarea principiului celor patru ochi: " + ex.getMessage());
    }

    @Test
    @DisplayName("DOM-CRIT-01: Transmiterea automata sub 10k garanteaza un ofiter aprobat distinct de creator")
    void testAutoApprovalAssignsDistinctOfficer() {
        UUID creatorId = UUID.randomUUID();
        FacturaFurnizor f = creeazaFacturaAprobata(5000.0, Currency.getInstance("EUR"), IdFurnizor.of(UUID.randomUUID()));

        UUID ordinId = facturaAppService.creeazaOrdinPlata(new CreeazaOrdinPlataCommand(f.getIdFactura(), Suma.of(5000.0, "EUR"), creatorId));
        assertNotNull(ordinId);

        // Fara autentificare (null officer si SecurityContext gol) -> trebuie sa respinga (HIGH-02)
        SecurityContextHolder.clearContext();
        TransmiteOrdinCommand cmd = new TransmiteOrdinCommand(ordinId, "RO99BTRL0000000000000001", null);
        assertThrows(AccessDeniedException.class,
                () -> facturaAppService.transmiteOrdin(cmd),
                "Fara context autentificat, transmiterea automata trebuie sa fie respinsa cu AccessDeniedException");

        // Cu ofiter financiar autentificat distinct de creator -> aproba si transmite folosind ID-ul real din SecurityContext
        UUID authOfficerId = UUID.randomUUID();
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(
                        authOfficerId.toString(), null,
                        List.of(new SimpleGrantedAuthority("ROLE_FINANCE")))
        );
        try {
            assertDoesNotThrow(() -> facturaAppService.transmiteOrdin(cmd));
        } finally {
            SecurityContextHolder.clearContext();
        }

        OrdinPlata ordin = ordinRepo.findById(ordinId).orElseThrow();
        assertEquals(StareOrdinPlata.TransmisLaBanca, ordin.getStareOrdin());
        assertEquals(authOfficerId, ordin.getAprobatDe());
        assertNotEquals(creatorId, ordin.getAprobatDe(),
                "Four-Eyes Principle: aprobatorul este garantat distinct de creator");
    }

    @Test
    @DisplayName("DOM-CRIT-01: Aprobarea si transmiterea de catre un ofiter distinct reuseste conform SoD")
    void testDistinctOfficerApprovalSucceeds() {
        UUID creatorId = UUID.randomUUID();
        UUID approvingOfficerId = UUID.randomUUID(); // Distinct officer
        FacturaFurnizor f = creeazaFacturaAprobata(5000.0, Currency.getInstance("EUR"), IdFurnizor.of(UUID.randomUUID()));

        UUID ordinId = facturaAppService.creeazaOrdinPlata(new CreeazaOrdinPlataCommand(f.getIdFactura(), Suma.of(5000.0, "EUR"), creatorId));
        assertNotNull(ordinId);

        TransmiteOrdinCommand cmd = new TransmiteOrdinCommand(ordinId, "RO99BTRL0000000000000001", approvingOfficerId);
        assertDoesNotThrow(() -> facturaAppService.transmiteOrdin(cmd));

        OrdinPlata ordin = ordinRepo.findById(ordinId).orElseThrow();
        assertEquals(StareOrdinPlata.TransmisLaBanca, ordin.getStareOrdin());
        assertEquals(approvingOfficerId, ordin.getAprobatDe());
    }
}
