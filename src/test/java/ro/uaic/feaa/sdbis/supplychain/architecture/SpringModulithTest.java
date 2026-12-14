package ro.uaic.feaa.sdbis.supplychain.architecture;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.modulith.core.ApplicationModules;
import ro.uaic.feaa.sdbis.supplychain.SupplyChainApplication;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("Spring Modulith Structural Verification (ADR-002)")
public class SpringModulithTest {

    @Test
    @DisplayName("Verifica ca structura monolitului modular respecta regulile Spring Modulith")
    void verifyModularMonolith() {
        ApplicationModules modules = ApplicationModules.of(SupplyChainApplication.class);
        System.out.println("DEBUG SPRING MODULITH DETECTED MODULES: " + modules);
        // Strictly enforce all bounded-context boundaries (comenzi, calitate, facturi, shared, securitate, notificari).
        // 'infrastructure' is the Spring Boot composition root (Dashboard, Data REST, Metadata wiring).
        List<String> unexpectedViolations = modules.detectViolations().getMessages().stream()
                .filter(msg -> !msg.startsWith("Module 'infrastructure' depends on"))
                .toList();
        assertTrue(
                unexpectedViolations.isEmpty(),
                () -> "Unexpected Spring Modulith violations:\n" + String.join("\n", unexpectedViolations)
        );
    }
}
