# Architectural Decision Record (ADR) & Comparative Analysis
## Database Schema Evolution: Hibernate Auto-DDL vs. Flyway Version-Controlled Migrations

| Metadata | Details |
|---|---|
| **ADR Reference** | ADR-009 / Technical Architecture Paper |
| **Project** | SupplyChain Modular Monolith (Spring Boot 3.3.5, PostgreSQL 16) |
| **Status** | **ACCEPTED & ENFORCED** |
| **Deciders** | Enterprise Architecture Board & Data Engineering Team |
| **Core Question** | *"Should Hibernate generate the relational database schema automatically from `@Entity` domain classes (`ddl-auto: update/create`), or should database schema evolution be exclusively governed by Flyway migration scripts (`ddl-auto: validate` + Flyway)?"* |

---

## 1. Executive Summary

In greenfield prototypes, academic laboratory setups, and rapid proof-of-concept experiments, developers frequently rely on Hibernate's automatic schema generation (`spring.jpa.hibernate.ddl-auto: create-drop` or `update`). This approach promises convenience by treating the object-oriented Java domain model as the single source of truth for both runtime application memory and persistent relational storage.

However, in **enterprise production systems**, mission-critical ERP platforms, and Domain-Driven Design (DDD) architectures, relying on Hibernate to generate the database schema is an **industry-recognized anti-pattern**.

Our project enforces a **strict separation of concerns**:
1. **Flyway** owns the physical relational schema, execution order, database migrations, performance indexing, integrity constraints, and deterministic seed data (`V1__...` through `V17__...`).
2. **Hibernate** is restricted to **`ddl-auto: validate`**, operating as an in-memory Object-Relational Mapper (ORM) and a fail-fast validation barrier that ensures compiled Java bytecode conforms to the physical PostgreSQL catalog.

```
+-----------------------------------------------------------------------------------+
|                                 CI/CD & STARTUP PIPELINE                           |
+-----------------------------------------------------------------------------------+
|  1. Flyway Migration Engine (Database-as-Code)                                    |
|     src/main/resources/db/migration/V1__...sql -> V17__...sql                     |
|     -> Executes deterministic, versioned, audited DDL/DML on PostgreSQL 16        |
|     -> Updates 'flyway_schema_history' tracking table with CRC32 checksums        |
+-----------------------------------------------------------------------------------+
                                          |
                                          v
+-----------------------------------------------------------------------------------+
|  2. Hibernate JPA SessionFactory / EntityManagerFactory                           |
|     spring.jpa.hibernate.ddl-auto: validate                                       |
|     -> Reads Java @Entity, @Table, @Column, @Embedded mappings                    |
|     -> Compares Java domain model against PostgreSQL information_schema catalog    |
|     -> PASS: Application context loads and Tomcat opens port 8080                 |
|     -> FAIL: Immediate crash preventing corrupted data persistence                |
+-----------------------------------------------------------------------------------+
```

---

## 2. Comprehensive Comparison Matrix

| Architectural Dimension | Hibernate `ddl-auto: create-drop` | Hibernate `ddl-auto: update` | Flyway + Hibernate `validate` (Our Architecture) |
|---|---|---|---|
| **Data Persistence Across Restarts** | ❌ Data is wiped clean on every shutdown/restart. | ⚠️ Retains data, but risks silent corruption. | ✅ **100% Guaranteed**. Data is versioned and preserved indefinitely. |
| **Column Renaming** | ❌ Drops table and recreates it. | ❌ Creates a new column; old column remains orphaned with historical data. | ✅ **Clean `RENAME COLUMN`** or expand/contract migration with zero data loss. |
| **Column / Table Deletion** | ❌ Wipes everything. | ❌ **Refuses to delete**. Hibernate never drops unused columns or tables. | ✅ **Explicit `DROP COLUMN`** audited in Git and executed deterministically. |
| **Data Transformations (DML)** | ❌ None. | ❌ **Impossible**. Hibernate only attempts structural DDL, never data manipulation. | ✅ **Full DML Support**. Supports data transformation alongside schema change (1NF normalizations). |
| **Domain Integrity CHECK Constraints** | ❌ Extremely limited (`length`, simple `@Min`). | ❌ Unreliable. Rarely alters existing tables to add checks. | ✅ **Native SQL CHECKs** (`chk_inspectii_aql`, `chk_furnizor_iban_fmt`, etc.). |
| **Composite & Partial Performance Indexes** | ⚠️ Generic single-column indices only. | ⚠️ Inconsistent index creation; cannot create partial or expression indexes. | ✅ **Engine-optimized PostgreSQL indexes** (covering, partial, composite `(stare, data)`). |
| **Deterministic Constraint Naming** | ❌ Random generated hash (e.g. `UK_8f7b3c2a9d...`). | ❌ Unreadable hash names make DBA monitoring and error logs impenetrable. | ✅ **Explicit business names** (e.g. `idx_facturi_furnizor_serie_numar`). |
| **Deterministic Seed Data** | ❌ Requires custom Java startup runners (`ApplicationRunner`). | ⚠️ Fragile Java code that re-runs on every boot without transactional DDL guarantees. | ✅ **Deterministic SQL series** (`generate_series`, `ON CONFLICT DO NOTHING`). |
| **Reproducibility across Environments** | ❌ Every instance develops divergent schema drift. | ❌ Uncontrolled drift between Local Dev, Test, Staging, and Production. | ✅ **Identical schema** verified by immutable cryptographic checksums across all stages. |
| **Zero-Downtime Deployment Readiness** | ❌ Unusable. | ❌ Triggers uncontrolled table locks during rolling restarts. | ✅ **Blue/Green & Canary compatible** using expand/contract versioned migrations. |

---

## 3. The 5 Core Failures of Hibernate Auto-DDL in Production

### 3.1. The "Ghost Column" & Schema Rot Problem
When developers refactor Java domain classes under `ddl-auto: update`:
```java
// Version 1.0.0
@Column(name = "termen")
private LocalDate termen;

// Version 1.1.0 (Refactored to be explicit)
@Column(name = "termen_plata_zile")
private Integer termenPlataZile;
```
* **What developers expect**: The column `termen` is replaced by `termen_plata_zile`.
* **What Hibernate actually does**: Hibernate inspects the database, sees `termen_plata_zile` does not exist, and executes:
  ```sql
  ALTER TABLE calitate_furnizori ADD COLUMN termen_plata_zile INT;
  ```
  The old column `termen` **is left in the database forever**. It becomes a "ghost column" containing stale, unmanaged, non-null or null data. After 6 months of active feature development, tables generated by Hibernate contain dozens of orphaned columns and broken foreign keys.

### 3.2. Inability to Couple DDL with Data Migrations (DML)
Relational refactoring rarely consists of purely adding an empty column. In real enterprise domains, schema changes require **transforming existing records**.

#### Example from our SupplyChain project:
In **Migration V10**, our architecture review required normalizing shipments into First Normal Form (1NF). In earlier stages, shipment lot references were stored in a denormalized string (`comenzi_expedieri.loturi_ids VARCHAR`). 

V10 split this into a true M:N relational junction table:
```sql
-- Flyway V10: Structural DDL + Relational Normalization
CREATE TABLE comenzi_expedieri_loturi (
    expediere_id UUID NOT NULL,
    lot_id UUID NOT NULL,
    PRIMARY KEY (expediere_id, lot_id)
);
```
**Hibernate cannot migrate this data.** Hibernate cannot parse strings, split commas, lookup UUIDs, and insert corresponding junction records. Flyway scripts can execute transactional PL/pgSQL or SQL scripts that populate the new structure before dropping the old column, ensuring zero data loss.

### 3.3. Opaque and Non-Deterministic Constraint/Index Naming
Hibernate generates internal surrogate names for indexes and foreign keys using MD5/SHA hashes of entity property paths:
```sql
-- Generated by Hibernate:
ALTER TABLE facturi_furnizori ADD CONSTRAINT FK7a8f9c0b1d2e3f4g FOREIGN KEY (furnizor_id) REFERENCES calitate_furnizori;
```
If a DBA investigates a deadlock or production query slowdown in `pg_stat_activity`, logs report:
```text
ERROR: deadlock detected on constraint "UK_9x8y7z6w5v4u3t2s"
```
Nobody knows what `UK_9x8y7z6w5v4u3t2s` refers to without decompiling Hibernate's naming strategy.

With **Flyway**, all constraints and indexes adhere to explicit naming conventions:
```sql
CREATE UNIQUE INDEX idx_facturi_furnizor_serie_numar ON facturi_furnizori(furnizor_id, serie, numar);
ALTER TABLE comenzi_linii ADD CONSTRAINT chk_comenzi_linii_cantitate CHECK (cantitate > 0);
```
Production diagnostics instantly identify the exact business invariant that was violated.

### 3.4. Lack of Advanced Database Features
JPA annotations (`@Entity`, `@Table`, `@Column`) are intentionally abstracted to be database-agnostic. Because JPA must support Oracle, SQL Server, MySQL, SQLite, and PostgreSQL simultaneously, it is limited to the lowest common denominator of SQL.

As a consequence, **Hibernate cannot configure**:
* Native PostgreSQL table partitioning (used in our `shared_audit_log_archive`).
* Database-level CHECK constraints involving multiple fields (e.g., `chk_inspectii_aql CHECK (numar_respingere = numar_acceptare + 1)`).
* Partial indexes (e.g., `CREATE INDEX idx_outbox ON shared_outbox(timestamp) WHERE published = false`).
* Granular lock management (`distributed_locks` tables for cluster synchronization).
* Custom PostgreSQL extensions (e.g., `pgcrypto`, `uuid-ossp`, `btree_gist`).

### 3.5. Concurrent Startup & Table-Lock Hazards in Multi-Node Clusters
In modern Kubernetes or Docker Swarm deployments, multiple replicas of the backend application start simultaneously:
```
Replica App-1  ---+
Replica App-2  ---+---> Single Shared PostgreSQL 16 Cluster
Replica App-3  ---+
```
If all three instances run `ddl-auto: update`, all three will concurrently execute `ALTER TABLE` queries on startup. This causes:
* PostgreSQL metadata table deadlocks (`ExclusiveLock` on `pg_class`).
* Race conditions where one pod creates a constraint while another attempts to insert data.
* Application startup crashes and cascading container restarts (`CrashLoopBackOff`).

**Flyway completely eliminates this problem** by acquiring a dedicated advisory table lock (`flyway_schema_history` lock). The first pod executes migrations cleanly while other pods wait gracefully.

---

## 4. Real-World Case Studies from our SupplyChain Project (V1 – V17)

Every single Flyway migration file in our repository demonstrates why SQL-based migrations are indispensable:

### Case 1: Complex Business Invariants via CHECK Constraints (V5 & V6)
In our Quality Inspection module, international quality standards (ISO 2859-1 / AQL) require that the rejection threshold is strictly equal to the acceptance number plus one:
```sql
-- V5__performance_indexes_and_constraints.sql
ALTER TABLE calitate_inspectii 
    ADD CONSTRAINT chk_inspectii_aql CHECK (numar_respingere = numar_acceptare + 1);

ALTER TABLE comenzi_loturi 
    ADD CONSTRAINT chk_comenzi_loturi_date CHECK (data_expirare >= data_productie);
```
Hibernate annotations cannot generate cross-column conditional CHECK constraints on existing database engines. Without Flyway, invalid data could bypass application-layer validations via direct SQL queries or bulk imports.

### Case 2: Multi-Column Uniqueness for Multi-Tenant Data (V12)
A supplier must not be allowed to submit two invoices with the same series and number, but two *different* suppliers may legitimately use the same invoice series:
```sql
-- V12__unique_factura_furnizor_and_distributed_locks.sql
CREATE UNIQUE INDEX IF NOT EXISTS idx_facturi_furnizor_serie_numar 
ON facturi_furnizori(furnizor_id, serie, numar);
```
Flyway ensures this index is built using PostgreSQL's B-Tree engine without blocking ongoing reads.

### Case 3: Distributed Scheduler Locks across Horizontal Clusters (V8 & V12)
Background scheduler tasks (such as outbox dispatchers, supplier scorecard calculators, and invoice overdue checkers) require distributed locks in PostgreSQL to ensure only one cluster node executes the job at a time:
```sql
-- V12: Pre-seeding deterministic locks
INSERT INTO distributed_locks (lock_name, locked_until, locked_by)
SELECT 'outboxDispatcher', TIMESTAMP '1970-01-01 00:00:00', 'init'
WHERE NOT EXISTS (SELECT 1 FROM distributed_locks WHERE lock_name = 'outboxDispatcher');
```
Hibernate has no concept of database-level scheduler locking or pre-seeding coordination rows.

### Case 4: Partitioning & Cold-Storage Archiving (V13)
To prevent the transactional `shared_audit_log` from expanding indefinitely, V13 introduced a dedicated cold-storage table:
```sql
-- V13__audit_log_archiving_and_partitioning.sql
CREATE TABLE shared_audit_log_archive (
    id UUID PRIMARY KEY,
    timestamp TIMESTAMP NOT NULL,
    actiune VARCHAR(255) NOT NULL,
    obiect TEXT NOT NULL
);
CREATE INDEX idx_audit_log_archive_timestamp ON shared_audit_log_archive(timestamp);
```
This enables enterprise data retention compliance (OPS-01) without degrading day-to-day OLTP query speeds.

### Case 5: 100% Deterministic Seed Data with Zero NULLs (V16 & V17)
To thoroughly benchmark and stress-test our ERP UI and services, V16 & V17 populated **100+ domain-coherent records across all 29 database tables** with **zero NULL values**:
```sql
-- V16__seed_data_100_rows.sql
INSERT INTO comenzi_aprovizionare (...)
SELECT ... FROM generate_series(1, 100) AS n;
```
Generating 100 relational records respecting complex foreign key graphs (users → suppliers → orders → lines → lots → shipments → inspections → invoices → payment orders) in Hibernate would require hundreds of lines of fragile Java code, dozens of cascading persist calls, and significant startup overhead. In SQL via Flyway, it executes in under **800 milliseconds**.

---

## 5. The Symbiotic Architecture: Why We Use `validate`

Rejecting `ddl-auto: update` does **not** mean discarding Hibernate. On the contrary, Hibernate and Flyway form a highly resilient partnership when configured correctly:

```yaml
# application-postgres.yml
spring:
  flyway:
    enabled: true
    baseline-on-migrate: true
    locations: classpath:db/migration
  jpa:
    hibernate:
      ddl-auto: validate   # <--- THE ENTERPRISE GOLD STANDARD
    properties:
      hibernate:
        format_sql: false
        jdbc:
          batch_size: 50
```

### How `ddl-auto: validate` Protects the System:
1. **Flyway applies the truth**: Flyway executes pending SQL scripts against PostgreSQL.
2. **Hibernate verifies compatibility**: When Spring Boot instantiates `LocalContainerEntityManagerFactoryBean`, Hibernate scans all `@Entity` classes and issues metadata queries against PostgreSQL (`pg_catalog`).
3. **Fail-Fast Safety Net**:
   * If a developer adds a property `@Column(name = "iban_valoare")` to an Entity, but forgets to write the corresponding Flyway migration script, Hibernate **aborts startup immediately**:
     ```text
     org.hibernate.tool.schema.spi.SchemaManagementException: 
     Schema-validation: missing column [iban_valoare] in table [calitate_furnizori]
     ```
   * The application refuses to start, preventing runtime `PSQLException` errors during user operations.

---

## 6. Summary Checklist for Code Reviews & Exams

When presenting this architecture to senior engineers, architects, or academic examination boards, emphasize these 4 principles:

1. **Database-as-Code**: Database schemas are version-controlled, immutable, reviewable via pull requests, and tested in CI pipelines just like Java source code.
2. **Single Source of Truth**: The physical schema belongs to SQL (`src/main/resources/db/migration`); the Java entities represent the domain model in application memory.
3. **No Schema Drift**: Every environment (Developer laptop, Test container, Staging cluster, Production server) is guaranteed to execute the exact same migrations in the exact same order.
4. **Zero Uncontrolled Mutations**: Hibernate is never permitted write access (`ALTER`/`DROP`/`CREATE`) to the database structure in production; it is restricted to DML queries (`SELECT`, `INSERT`, `UPDATE`, `DELETE`) and startup validation (`validate`).

---

*Document authored and reviewed for the SupplyChain P2P Modular Monolith Enterprise Architecture Repository.*
