package ro.uaic.feaa.sdbis.supplychain.securitate;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.annotation.Transactional;
import ro.uaic.feaa.sdbis.supplychain.comenzi.application.ComandaApplicationService;
import ro.uaic.feaa.sdbis.supplychain.comenzi.application.command.AnuleazaComandaCommand;
import ro.uaic.feaa.sdbis.supplychain.comenzi.domain.ComandaAprovizionare;
import ro.uaic.feaa.sdbis.supplychain.comenzi.domain.ComandaRepo;
import ro.uaic.feaa.sdbis.supplychain.shared.IdComanda;
import ro.uaic.feaa.sdbis.supplychain.shared.IdFurnizor;

import java.time.LocalDate;
import java.util.Collections;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

@SpringBootTest
@Transactional
@DisplayName("Security - IDOR / BOLA Ownership Validation Tests (FIX SEC-HIGH-01)")
public class OrderAuthorizationIdorTest {

    @Autowired
    private ComandaApplicationService comandaService;

    @Autowired
    private ComandaRepo comandaRepo;

    @Test
    @DisplayName("SEC-HIGH-01: Cumparatorul B nu poate anula comanda apartinand Cumparatorului A (IDOR)")
    void testBuyerCannotCancelAnotherBuyersOrder() {
        UUID buyerA = UUID.randomUUID();
        UUID buyerB = UUID.randomUUID();
        IdComanda comandaId = IdComanda.of(UUID.randomUUID());
        IdFurnizor furnizorId = IdFurnizor.of(UUID.randomUUID());

        ro.uaic.feaa.sdbis.supplychain.comenzi.domain.LinieComanda linie1 = new ro.uaic.feaa.sdbis.supplychain.comenzi.domain.LinieComanda(
                ro.uaic.feaa.sdbis.supplychain.shared.CodMaterial.of("MAT-IDOR-01"),
                ro.uaic.feaa.sdbis.supplychain.comenzi.domain.Cantitate.of(5.0, "BUC"),
                ro.uaic.feaa.sdbis.supplychain.comenzi.domain.PretUnitar.of(50.0, "EUR")
        );
        ComandaAprovizionare comanda = new ComandaAprovizionare(
                comandaId, "CMD-IDOR-01", furnizorId, buyerA, LocalDate.now(), LocalDate.now().plusDays(10), "DEP-CENTRAL", Collections.singletonList(linie1)
        );
        comandaRepo.save(comanda);

        // Simulăm contextul de securitate al Cumparatorului B
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(buyerB.toString(), null,
                        Collections.singletonList(new SimpleGrantedAuthority("ROLE_PROCUREMENT")))
        );

        try {
            assertThrows(AccessDeniedException.class, () -> {
                comandaService.anuleazaComanda(new AnuleazaComandaCommand(comandaId, "Anulare ilegitima"));
            }, "Trebuie sa arunce AccessDeniedException cand utilizatorul nu este proprietarul comenzii");
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    @Test
    @DisplayName("SEC-HIGH-01: Administratorul poate anula orice comanda conform privilegiilor administrative")
    void testAdminCanCancelAnyOrder() {
        UUID buyerA = UUID.randomUUID();
        IdComanda comandaId = IdComanda.of(UUID.randomUUID());
        IdFurnizor furnizorId = IdFurnizor.of(UUID.randomUUID());

        ro.uaic.feaa.sdbis.supplychain.comenzi.domain.LinieComanda linie2 = new ro.uaic.feaa.sdbis.supplychain.comenzi.domain.LinieComanda(
                ro.uaic.feaa.sdbis.supplychain.shared.CodMaterial.of("MAT-IDOR-02"),
                ro.uaic.feaa.sdbis.supplychain.comenzi.domain.Cantitate.of(5.0, "BUC"),
                ro.uaic.feaa.sdbis.supplychain.comenzi.domain.PretUnitar.of(50.0, "EUR")
        );
        ComandaAprovizionare comanda = new ComandaAprovizionare(
                comandaId, "CMD-IDOR-02", furnizorId, buyerA, LocalDate.now(), LocalDate.now().plusDays(10), "DEP-CENTRAL", Collections.singletonList(linie2)
        );
        comandaRepo.save(comanda);

        // Simulăm contextul de securitate al Administratorului
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("admin-system", null,
                        Collections.singletonList(new SimpleGrantedAuthority("ROLE_ADMIN")))
        );

        try {
            assertDoesNotThrow(() -> {
                comandaService.anuleazaComanda(new AnuleazaComandaCommand(comandaId, "Anulare de administrator"));
            });
        } finally {
            SecurityContextHolder.clearContext();
        }
    }
}
