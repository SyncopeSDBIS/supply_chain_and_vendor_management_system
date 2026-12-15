# TRIDENT Supply Chain ERP — Ghid Arhitectural: REST API, Cerințe Nonfuncționale (NFR) & Spring Data REST HATEOAS Explorer (Richardson Level 3)

Acest document prezintă arhitectura tehnică reală a sistemului **TRIDENT — Supply Chain & Procure-to-Pay ERP** (Spring Boot 3.3.5, Java 21, PostgreSQL 16, RabbitMQ, React/Vite), acoperind:
1. **Design-ul REST API Enterprise** (V1 canonic, Content Negotiation, RFC 7807, ETag/If-Match, Idempotență, Multi-Currency FX);
2. **Spring Data REST & HATEOAS Explorer** (Richardson Maturity Model Level 3, `HAL+JSON`, Proiecții, `BackendIdConverter`, politică de securitate Zero-Bypass);
3. **Cerințele Nonfuncționale (NFR — ISO/IEC 25010)** implementate și verificate automat prin teste.

---

## 1. Arhitectura REST API Enterprise

Backend-ul urmează modelul **Modular Monolith** (verificat automat cu **Spring Modulith** și **ArchUnit**), cu 3 bounded contexts de business (`comenzi`, `facturi`, `calitate`), un modul de securitate (`securitate`), un shared kernel (`shared`) și rădăcina de compoziție (`infrastructure`).

### 1.1 Traseul complet al unui Request HTTP

Fiecare apel API traversează un pipeline strict ordonat înainte de a ajunge în logica de domeniu:

```mermaid
flowchart LR
    Client["Client SPA / API Consumer"] --> F1["1. RequestCorrelationFilter<br/>(X-Request-Id + SLF4J MDC)"]
    F1 --> F2["2. RateLimitingFilter<br/>(300/min API | 15/min Auth)"]
    F2 --> F3["3. RbacSecurityFilter<br/>(JWT HS256 + Revoked Check)"]
    F3 --> Ctrl["4. REST Controller V1<br/>(@Valid, @PreAuthorize, ETag)"]
    Ctrl --> App["5. Application / Query Service<br/>(CQRS, TransactionTemplate)"]
    App --> Dom["6. Domain Aggregate (DDD)<br/>(Invarianti, SoD, State Machine)"]
    Dom --> DB[("PostgreSQL 16<br/>Flyway V1..V26")]
    App -.->|"Eroare"| GEH["GlobalExceptionHandler<br/>(RFC 7807 ProblemDetail + requestId)"]
    GEH -.-> Client
```

### 1.2 Concepte cheie (și de ce sunt valoroase în producție)

| Concept | Unde este implementat | Ce face concret & de ce contează |
|---|---|---|
| **RFC 7807 `ProblemDetail`** | `GlobalExceptionHandler.java` | În loc de erori ad-hoc (`{"msg": "eroare"}`), toate excepțiile întorc un contract standardizat (`type`, `title`, `status`, `detail`, `fieldErrors`, `timestamp`, `requestId`). Frontend-ul afișează erorile pe câmpuri fără cod hardcodat, iar `requestId` permite găsirea instantanee a stack-trace-ului în log-uri. |
| **HTTP `ETag` & `If-Match` (Optimistic Concurrency)** | `ETagUtils.java`, `ComandaV1Ctrl`, `FacturaV1Ctrl`, `CalitateV1Ctrl` | Fiecare `GET /{id}` trimite versiunea agregatului (`@Version`) în header-ul `ETag: "3"`. La `PATCH`/`PUT`/`DELETE`, dacă un alt utilizator a modificat între timp resursa, serverul răspunde cu **`412 Precondition Failed`** (previne *Lost Update* fără să blocheze rânduri în baza de date). |
| **Content Negotiation (`JSON` / `XML`)** | `application.properties`, controllere REST | Același endpoint poate răspunde în `application/json` sau `application/xml` pe baza header-ului `Accept` sau a parametrului `?format=xml`, facilitând integrarea cu sisteme ERP/EDI externe (ex. SAP, e-Factura). |
| **Idempotency Keys (Plăți Stripe)** | `StripePaymentsV1Ctrl.java`, `InboxEventEntity` | Fiecare `PaymentIntent.create` trimite cheia deterministă `pi-elements-{ordinId}-{version}`. Dacă rețeaua cade și clientul retrimite cererea, Stripe NU taxează de două ori; în paralel, tabela `shared_inbox_events` garantează că webhook-urile duplicate sunt ignorate idempotent. |
| **Four-Eyes Principle (Segregation of Duties)** | `OrdinPlata.java`, `FacturaApplicationService.java` | Creatorul unui Ordin de Plată **nu îl poate aproba sau transmite** singur la bancă — verificarea se face pe identitatea criptografică din JWT (`creatDe != aprobator`), cu pragul de `10.000 EUR` convertit real în moneda ordinului prin cursul BNR/ECB. |
| **Multi-Currency Live FX Engine** | `ExchangeRateService.java`, `FxRatesV1Ctrl.java`, `V26__fx_rates_table.sql` | Preia live cursul oficial XML al BNR (`curs.bnr.ro/nbrfxrates.xml`), face failover automat pe ECB/Frankfurter (`api.frankfurter.dev/v1/latest`), persistă istoricul zilnic în PostgreSQL (`fx_rates`) și îl folosește în 3-Way Match, Dashboard și praguri financiare. |

### 1.3 Principalele Familii de Endpoint-uri REST V1

- **Autentificare & Identitate:** `POST /api/v1/auth/login`, `/refresh` (cookie `HttpOnly; SameSite=Strict`), `/logout` (revocare persistentă JWT), `/impersonate`, `GET /api/v1/auth/me`
- **Procurement (Comenzi):** `GET/POST /api/v1/comenzi`, `PATCH/DELETE /api/v1/comenzi/{id}`, aprobări, confirmări, loturi, expedieri, recepții
- **Finance & Treasury:** `GET/POST /api/v1/facturi`, `PATCH/DELETE /api/v1/facturi/{id}`, 3-Way Match (`/reconciliere`), NIR, Ordine de Plată, Stripe Elements (`POST /api/v1/payments/create-intent`, `GET /api/v1/payments/{pi}/sync`)
- **Quality & AVL:** `GET/POST/PUT/DELETE /api/v1/calitate/furnizori`, AQL Inspections, NCR-8D
- **Foreign Exchange (FX):** `GET /api/v1/fx/rates?base=RON`, `POST /api/v1/fx/refresh`, `GET /api/v1/fx/convert?amount=100&from=EUR&to=RON`
- **Executive Dashboard & Telemetry:** `GET /api/v1/dashboard/summary?range=30d&currency=RON`
- **Audit, DMS & HATEOAS:** `GET /api/v1/audit`, `POST/GET/DELETE /api/v1/documente`, `GET /api/data-rest/**`

---

## 2. Spring Data REST & HATEOAS Explorer (Richardson Level 3)

### 2.1 Ce este Modelul de Maturitate Richardson & de ce Level 3 (HATEOAS) e special?

**HATEOAS** (*Hypermedia As The Engine Of Application State*) reprezintă nivelul maxim (**Level 3**) în clasificarea API-urilor REST propusă de Leonard Richardson.

Ideea centrală: **răspunsul serverului nu conține doar date, ci și link-urile (`_links`) către resursele asociate și acțiunile permise în continuare** — exact cum un om navighează pe web dând click pe link-uri, fără să memoreze URL-uri.

```mermaid
flowchart TD
    L0["Level 0 — Swamp of POX<br/>Un singur endpoint POST /rpc pentru orice acțiune"] --> L1["Level 1 — Resources<br/>Resurse separate (/comenzi, /facturi), dar verbe abuzate"]
    L1 --> L2["Level 2 — HTTP Verbs & Status Codes<br/>GET, POST, PATCH, DELETE + 200, 201, 204, 404, 409, 412"]
    L2 --> L3["Level 3 — Hypermedia Controls (HATEOAS / HAL+JSON)<br/>Descoperire dinamică prin _links, _embedded, profile (ALPS)"]
```

### 2.2 Cum funcționează TRIDENT HATEOAS Explorer (`/system/data-rest` ↔ `/api/data-rest`)

În TRIDENT, **Spring Data REST** expune automat o hartă navigabilă `application/hal+json` la baza `/api/data-rest` (configurată în `SpringDataRestConfig.java` și `spring.data.rest.detection-strategy=annotated`), consumată vizual de pagina **Data REST Explorer** (`/system/data-rest`) din frontend:

```mermaid
sequenceDiagram
    actor Auditor as Admin / Auditor (UI)
    participant Explorer as DataRestExplorerView (/system/data-rest)
    participant SDR as Spring Data REST (/api/data-rest)
    participant DB as PostgreSQL 16

    Auditor->>Explorer: Deschide HATEOAS Explorer
    Explorer->>SDR: GET /api/data-rest (Bearer JWT)
    SDR-->>Explorer: 200 OK (HAL Root: _links către toate colecțiile + profile ALPS)

    Auditor->>Explorer: Click pe link-ul "comenzi-data"
    Explorer->>SDR: GET /api/data-rest/comenzi-data?page=0&size=20&projection=summary
    SDR->>DB: SELECT paginat + count
    DB-->>SDR: Rânduri + version (ETag)
    SDR-->>Explorer: 200 OK (_embedded.comenzi, page metadata, _links: self, next, last, search)

    Auditor->>Explorer: Click pe un nod din Breadcrumb Trail sau _links.self
    Explorer->>SDR: GET /api/data-rest/comenzi-data/{uuid}
    SDR-->>Explorer: 200 OK + Header ETag: "4" + _links

    Auditor->>Explorer: Încearcă DELETE pe audit-logs-data
    Explorer->>SDR: DELETE /api/data-rest/audit-logs-data/{uuid}
    SDR-->>Explorer: 405 Method Not Allowed (Imutabilitate garantată de ExposureConfiguration)
```

### 2.3 Concepte avansate implementate în `SpringDataRestConfig.java`

1. **Auto-Discovery Root & ALPS Profiles (`/api/data-rest/profile`):**
   - Explorer-ul nu are liste hardcodate de endpoint-uri; pornește din `/api/data-rest`, citește `_links` și construiește dinamic bara de breadcrumbs (`ERP > System & Audit > Data REST Explorer > /comenzi-data > {id}`).
2. **Proiecții HAL (`ComandaRestSummaryProjection`, `OrdinPlataRestSummaryProjection`):**
   - Permit interogări ușoare (`?projection=summary`) care întorc doar câmpurile esențiale ale agregatului, reducând payload-ul JSON și evitând serializarea grafurilor adânci.
3. **`BackendIdConverter` pentru Value Objects DDD (`IdComanda`, `IdFurnizor`):**
   - În DDD, identificatorii sunt tipuri puternice (`IdComanda`, nu `UUID` brut). Spring Data REST nu ar ști nativ cum să mapeze un segment URL `/comenzi-data/550e8400-...` la `IdComanda`. `BackendIdConverter` traduce bidirecțional și transparent `String UUID ↔ IdComanda / IdFurnizor`.
4. **Securitate Zero-Bypass (`ExposureConfiguration`):**
   - **Resurse strict Read-Only (`AuditLogEntry`, `DocumentAtasatEntity`):** toate metodele de scriere (`POST`, `PUT`, `PATCH`, `DELETE`) sunt dezactivate la nivel de framework → serverul răspunde cu **`405 Method Not Allowed`**, garantând că jurnalul de audit nu poate fi alterat nici măcar de un administrator.
   - **Agregate de domeniu (`ComandaAprovizionare`, `Furnizor`, `FacturaFurnizor`, `NIR`, `OrdinPlata`, `RaportNeconformitate`, `InspectieCalitate`):** `POST`, `PUT` și `DELETE` sunt blocate pe Data REST pentru a preveni ocolirea invarianților DDD, a evenimentelor de domeniu (Outbox) și a principiului Four-Eyes.

---

## 3. Cerințe Nonfuncționale (NFR — ISO/IEC 25010)

### 3.1 Securitate (Zero-Trust & Defense-in-Depth)

- **Autentificare & Sesiuni:**
  - Access Token **JWT `HS256`** cu durată scurtă (**30 minute**), validare explicită `alg=HS256`, `typ=JWT`, `iss`, respingere la pornire a cheilor default/slabe în producție.
  - Refresh Token stocat exclusiv în cookie **`HttpOnly; SameSite=Strict`** (invizibil pentru JavaScript → imunitate la furt de refresh token prin XSS).
  - Revocare imediată la logout prin tabela persistentă **`revoked_tokens`** (`V24`), curățată zilnic de scheduler.
- **Protecție Brute-Force & Abuz:**
  - **Progressive Account Lockout (`V25`):** 5 parole greșite consecutiv blochează temporar contul cu **`423 Locked`** și header `Retry-After`.
  - **Dual-Bucket Rate Limiting (`RateLimitingFilter`):** `300 req/min` pe API general, **`15 req/min`** pe `/auth/login`, `/auth/register`, `/auth/refresh`, cu protecție anti-OOM (cap la 10.000 IP-uri urmărite).
- **Autorizare & Integritate Date:**
  - RBAC pe 8 roluri, protecție **IDOR/BOLA** (verificarea proprietarului pe comenzi), interzicerea auto-retrogradării/auto-dezactivării adminului.
  - **Anti-XXE Full-Content Scan** pe fișiere XML încărcate în DMS + `Content-Security-Policy: sandbox` și `X-Content-Type-Options: nosniff` la descărcare.
  - **Hardening `prod`:** Swagger UI, OpenAPI JSON, H2 Console și public registration sunt dezactivate automat; bind-urile Postgres/RabbitMQ sunt restrânse pe `127.0.0.1`.

### 3.2 Fiabilitate, Reziliență & Consistență Distribuită

#### A. Transactional Outbox + Inbox + RabbitMQ Confirms + DLQ Parking Lot

Garantează livrare **At-Least-Once** fără pierdere de evenimente și procesare **Exactly-Once** (idempotentă) chiar dacă RabbitMQ sau un consumator pică în mijlocul tranzacției:

```mermaid
sequenceDiagram
    participant App as Application Service
    participant DB as PostgreSQL (ACID)
    participant Disp as OutboxDispatcherService
    participant MQ as RabbitMQ (Topic Exchange)
    participant Cons as Consumer (Inbox Idempotent)
    participant DLQ as Dead-Letter Parking Lot

    App->>DB: BEGIN TX: Salvează Agregat + INSERT shared_outbox_events
    DB-->>App: COMMIT (Atomic — ori ambele, ori niciuna)

    Disp->>DB: Citește evenimente nepublicate (TransactionTemplate)
    Disp->>MQ: Publică mesaj + Publisher Confirm (correlated, mandatory=true)
    MQ-->>Disp: ACK confirmat
    Disp->>DB: Marchează evenimentul PUBLISHED

    MQ->>Cons: Livrează mesaj
    Cons->>DB: Verifică & inserează eventId în shared_inbox_events
    alt Procesare reușită
        Cons-->>MQ: ACK
    else Eșec repetat după retries
        MQ->>DLQ: Rutează în Dead-Letter Queue + persistă în dead_letter_parking_lot
    end
```

#### B. Resilience4j Circuit Breaker & Retry (`ResilienceConfig.java`)

Protejează aplicația împotriva blocărilor în cascadă (*cascading failures*) atunci când un serviciu extern (BNR XML, ECB/Frankfurter, Stripe API) răspunde lent sau pică:

```mermaid
stateDiagram-v2
    [*] --> CLOSED
    CLOSED --> OPEN : Rata de eșec >= 50%<br/>(min 3 apeluri FX / 5 Stripe)
    OPEN --> HALF_OPEN : După waitDuration<br/>(3 min FX / 30s Stripe)
    HALF_OPEN --> CLOSED : Apelurile de probă reușesc<br/>(2 FX / 3 Stripe)
    HALF_OPEN --> OPEN : Apel de probă eșuează
```

- **Ce câștigăm concret:** dacă serverul BNR nu răspunde, după 3 eșecuri circuitul `fxBnr` trece în `OPEN` și următoarele cereri fac failover instant (**< 1 ms**, fără să mai aștepte timeout-ul de 4 secunde) către `fxFrankfurter`, iar dacă și acesta e `OPEN`, către ultimul curs real salvat în PostgreSQL (`fx_rates`).
- Pe **Stripe** (`stripeGateway`), erorile de validare `4xx` nu declanșează circuitul (sunt ignorate), dar căderile de rețea/`5xx` deschid circuitul și întorc curat **`503 Service Unavailable`**.

#### C. Alte mecanisme de fiabilitate
- **Distributed Locking (`DistributedLockJpaService`):** previne rularea dublă a schedulerelor (`verificaTimeoutConfirmareComenzi`, `syncDailyBnrFxRates`, `archiveOldAuditLogs` etc.) într-un cluster cu mai multe noduri.
- **Eliberare Conexiuni JDBC înainte de I/O extern:** în `StripePaymentsV1Ctrl` și `FacturaApplicationService`, citirea/scrierea DB se face în tranzacții scurte (`TransactionTemplate`), astfel încât apelul HTTP către Stripe nu ține blocată o conexiune HikariCP.
- **Graceful Shutdown:** `server.shutdown=graceful` + `spring.lifecycle.timeout-per-shutdown-phase=30s` + `async.executor.wait-for-tasks-on-shutdown=true` permit finalizarea cererilor active înainte de oprirea containerului.

### 3.3 Performanță & Scalabilitate

- **Backend & Persistență:**
  - `spring.jpa.open-in-view=false` (elimină anti-pattern-ul OSIV și query-urile lazy ascunse în faza de serializare JSON).
  - `hibernate.default_batch_fetch_size=50` + fetch join în 2 pași (verificat automat prin `NPlusOneOptimizationIntegrationTest`).
  - **HTTP Gzip Compression** (`server.compression.enabled=true`, `min-response-size=1024`) pe JSON/XML/Problem+JSON.
  - HikariCP configurat (`maximum-pool-size=20`, `leak-detection-threshold=5000ms`), `AbstractRepositoryJPA.findAll()` plafonat la 1000 rânduri, indecși DB dedicați (`V5`, `V9`, `V26`), arhivare rece a auditului mai vechi de 90 zile în batch-uri de 500 de rânduri.
- **Frontend:**
  - **Code-Splitting + Vendor `manualChunks`** (`vite.config.ts`): bundle-ul principal a fost redus de la **782 kB → 257 kB** (73 kB gzip), cu chunk-uri separate cache-abile pe termen lung (`vendor-react`, `vendor-tanstack`, `vendor-radix`, `vendor-forms`, `vendor-icons`, `vendor-stripe`).
  - **Page Visibility API:** auto-refresh-ul din Dashboard și liste se oprește automat când tab-ul browserului este ascuns și se reia instant la revenire.

### 3.4 Observabilitate & Auditabilitate

- **End-to-End Request Tracing (`X-Request-Id` + `MDC`):**
  - `RequestCorrelationFilter` atribuie fiecărui request un `X-Request-Id` (sau îl propagă pe cel valid al clientului, sanitizat anti-CRLF), îl injectează în fiecare linie de log (`[%X{requestId:-no-req}]`), în header-ul HTTP de răspuns și în corpul `ProblemDetail` al erorilor.
- **Metrici Prometheus (`/actuator/prometheus`):**
  - Exportă metrici JVM, HikariCP, HTTP latency (`http_server_requests_seconds`), RabbitMQ și starea circuit breaker-elor (`resilience4j_circuitbreaker_state`, `resilience4j_retry_calls_total`).
- **Health Checks Custom:** `OutboxHealthIndicator` monitorizează backlog-ul și eșecurile din Outbox, expus prin `/actuator/health` și verificat periodic de Docker `HEALTHCHECK`.

### 3.5 Mentenabilitate, Guvernanță Arhitecturală & DevOps

- **Fitness Functions automate în CI (`./mvnw test`):**
  - `SpringModulithTest` verifică granițele modulelor și absența dependențelor circulare.
  - 7 suite **ArchUnit** (`DddArchitectureRulesTest`, `DomainIsolationTest`, `LayerArchitectureTest`, `BoundedContextIsolationTest`, `DependencyCycleTest`, `AggregateEncapsulationTest`, `NamingConventionTest`) garantează că stratul `domain` nu depinde de Spring/REST.
  - **283 teste automate** (unit, integrare, securitate, NFR, FX, REST) + **11 scenarii BDD Cucumber** + raport **JaCoCo**.
- **Migrări Deterministe:** Flyway (`V1` → `V26`) + `spring.jpa.hibernate.ddl-auto=validate` în `prod`.
- **Containerizare Production-Grade (`Dockerfile` + `docker-compose.yml`):**
  - Build multi-stage (JDK 21 → JRE 21), utilizator non-root `supplychain`, flag-uri JVM container-aware (`-XX:+UseContainerSupport -XX:MaxRAMPercentage=75.0 -XX:+UseG1GC -XX:+HeapDumpOnOutOfMemoryError`), limite explicite `mem_limit` și `cpus` per serviciu.
  - Pipeline CI/CD complet pe GitHub Actions (backend Maven + frontend TypeScript, ESLint, Prettier, `npm audit`, Playwright E2E, Lighthouse CI assertions, GitHub Pages CD).
