package ro.uaic.feaa.sdbis.supplychain.integration;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.jdbc.DataSourceBuilder;
import org.springframework.boot.test.context.SpringBootTest;

import javax.sql.DataSource;

import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
@DisplayName("Integration Test: Validare Riguroasă Scripturi Migrare Flyway (V1..V15)")
public class FlywayMigrationIntegrationTest {

    @Test
    @DisplayName("Flyway Migration Execution Test: All migration scripts V1..V15 apply successfully to SQL schema")
    void testAllFlywayMigrationsExecuteCleanly() {
        DataSource flywayDataSource = DataSourceBuilder.create()
                .url("jdbc:h2:mem:flyway_testdb;DB_CLOSE_DELAY=-1;MODE=PostgreSQL")
                .driverClassName("org.h2.Driver")
                .username("sa")
                .password("")
                .build();

        Flyway flyway = Flyway.configure()
                .dataSource(flywayDataSource)
                .locations("classpath:db/migration")
                .target("15")
                .baselineOnMigrate(true)
                .load();

        var result = flyway.migrate();
        assertTrue(result.success, "Migrarile Flyway trebuie sa fie executate cu succes fara nicio eroare de sintaxa sau constrangere");
    }
}

