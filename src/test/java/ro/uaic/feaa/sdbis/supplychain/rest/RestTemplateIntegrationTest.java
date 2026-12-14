package ro.uaic.feaa.sdbis.supplychain.rest;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.*;
import ro.uaic.feaa.sdbis.supplychain.calitate.domain.Furnizor;
import ro.uaic.feaa.sdbis.supplychain.calitate.domain.FurnizorRepo;
import ro.uaic.feaa.sdbis.supplychain.calitate.domain.Iban;
import ro.uaic.feaa.sdbis.supplychain.comenzi.application.dto.ActualizareComandaRequest;
import ro.uaic.feaa.sdbis.supplychain.comenzi.application.dto.CreeazaComandaRequest;
import ro.uaic.feaa.sdbis.supplychain.comenzi.application.dto.LinieComandaRequestDTO;
import ro.uaic.feaa.sdbis.supplychain.comenzi.application.query.ComandaDetaliiView;
import ro.uaic.feaa.sdbis.supplychain.comenzi.presentation.ComandaCreatedResponse;
import ro.uaic.feaa.sdbis.supplychain.shared.IdFurnizor;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import java.math.BigDecimal;
import org.springframework.test.context.TestPropertySource;
import ro.uaic.feaa.sdbis.supplychain.calitate.application.CalitateApplicationService;
import ro.uaic.feaa.sdbis.supplychain.calitate.domain.Email;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@TestPropertySource(properties = {
        "security.allow-anonymous-fallback=true",
        "security.mock-headers.enabled=true"
})
@DisplayName("Sprint 4 - TestRestTemplate Endpoints Integration Tests (Criteriile 10, 11, 12, 14)")
public class RestTemplateIntegrationTest {

    @LocalServerPort
    private int port;

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private CalitateApplicationService calitateAppService;

    private String getBaseUrl() {
        return "http://localhost:" + port + "/api";
    }

    private IdFurnizor createApprovedSupplier() {
        IdFurnizor furnizorId = calitateAppService.inregistreazaFurnizor(
                "RO" + System.nanoTime(),
                "Furnizor Test RT SRL",
                null,
                Set.of(new Email("test@furnizor.ro")),
                new Iban("RO98BTRL0000000000000001"),
                Set.of("MAT-01", "TABLA-01"),
                null);
        calitateAppService.calificaFurnizor(furnizorId, "EVALUARE", "Trimite la evaluare");
        calitateAppService.calificaFurnizor(furnizorId, "APROBA", "Aprobat pentru teste");
        return furnizorId;
    }

    @Test
    @DisplayName("TestRestTemplate: Full CRUD Lifecycle pe /api/comenzi (POST, GET list, GET by ID, PUT, DELETE, 404 on missing)")
    void testFullComandaCrudLifecycle() {
        IdFurnizor fId = createApprovedSupplier();
        String nrComanda = "CMD-RT-" + System.nanoTime();

        // 1. POST /api/comenzi -> 201 Created & Location header
        HttpHeaders postHeaders = new HttpHeaders();
        postHeaders.setContentType(MediaType.APPLICATION_JSON);
        postHeaders.set("X-User-Role", "ROLE_PROCUREMENT");

        CreeazaComandaRequest createReq = new CreeazaComandaRequest(
                nrComanda,
                fId.getValue(),
                UUID.randomUUID(),
                LocalDate.now(),
                LocalDate.now().plusDays(10),
                "Depozit Nord",
                List.of(new LinieComandaRequestDTO("MAT-01", BigDecimal.valueOf(15.0), "BUC", BigDecimal.valueOf(100.0),
                        "EUR")));

        HttpEntity<CreeazaComandaRequest> postEntity = new HttpEntity<>(createReq, postHeaders);
        ResponseEntity<ComandaCreatedResponse> postResponse = restTemplate.exchange(
                getBaseUrl() + "/comenzi",
                HttpMethod.POST,
                postEntity,
                ComandaCreatedResponse.class);

        assertEquals(HttpStatus.CREATED, postResponse.getStatusCode());
        assertNotNull(postResponse.getBody());
        UUID comandaId = postResponse.getBody().comandaId();
        assertNotNull(comandaId);
        assertNotNull(postResponse.getHeaders().getLocation());
        assertTrue(postResponse.getHeaders().getLocation().toString().contains(comandaId.toString()));

        // 2. GET /api/comenzi -> 200 OK & List
        HttpHeaders getHeaders = new HttpHeaders();
        getHeaders.set("X-User-Role", "ROLE_PROCUREMENT");
        HttpEntity<Void> getEntity = new HttpEntity<>(getHeaders);

        ResponseEntity<String> listResponse = restTemplate.exchange(
                getBaseUrl() + "/comenzi",
                HttpMethod.GET,
                getEntity,
                String.class);
        assertEquals(HttpStatus.OK, listResponse.getStatusCode());
        assertNotNull(listResponse.getBody());
        assertTrue(listResponse.getBody().contains(nrComanda));

        // 3. GET /api/comenzi/{id} JSON -> 200 OK & Typed DTO deserialization
        HttpHeaders jsonHeaders = new HttpHeaders();
        jsonHeaders.set("Accept", MediaType.APPLICATION_JSON_VALUE);
        jsonHeaders.set("X-User-Role", "ROLE_PROCUREMENT");
        HttpEntity<Void> jsonEntity = new HttpEntity<>(jsonHeaders);

        ResponseEntity<ComandaDetaliiView> getDetailResponse = restTemplate.exchange(
                getBaseUrl() + "/comenzi/" + comandaId,
                HttpMethod.GET,
                jsonEntity,
                ComandaDetaliiView.class);
        assertEquals(HttpStatus.OK, getDetailResponse.getStatusCode());
        assertNotNull(getDetailResponse.getBody());
        assertEquals(comandaId, getDetailResponse.getBody().id());
        assertEquals(nrComanda, getDetailResponse.getBody().numarComanda());

        // 4. GET /api/comenzi/{id} XML -> 200 OK & Content-Type XML
        HttpHeaders xmlHeaders = new HttpHeaders();
        xmlHeaders.set("Accept", MediaType.APPLICATION_XML_VALUE);
        xmlHeaders.set("X-User-Role", "ROLE_PROCUREMENT");
        HttpEntity<Void> xmlEntity = new HttpEntity<>(xmlHeaders);

        ResponseEntity<String> getXmlResponse = restTemplate.exchange(
                getBaseUrl() + "/comenzi/" + comandaId,
                HttpMethod.GET,
                xmlEntity,
                String.class);
        assertEquals(HttpStatus.OK, getXmlResponse.getStatusCode());
        assertNotNull(getXmlResponse.getBody());
        assertTrue(getXmlResponse.getHeaders().getContentType().includes(MediaType.APPLICATION_XML));
        assertTrue(getXmlResponse.getBody().contains("<comanda>"));

        // 5. PUT /api/comenzi/{id} -> 200 OK & Update persisted
        HttpHeaders putHeaders = new HttpHeaders();
        putHeaders.setContentType(MediaType.APPLICATION_JSON);
        putHeaders.set("X-User-Role", "ROLE_PROCUREMENT");

        ActualizareComandaRequest updateReq = new ActualizareComandaRequest(
                comandaId,
                LocalDate.now().plusDays(20),
                "Depozit Central Modernizat");
        HttpEntity<ActualizareComandaRequest> putEntity = new HttpEntity<>(updateReq, putHeaders);

        ResponseEntity<String> putResponse = restTemplate.exchange(
                getBaseUrl() + "/comenzi/" + comandaId,
                HttpMethod.PUT,
                putEntity,
                String.class);
        System.out.println("DEBUG_PUT_RESPONSE: " + putResponse.getStatusCode() + " -> " + putResponse.getBody());
        assertEquals(HttpStatus.OK, putResponse.getStatusCode());

        // 6. DELETE /api/comenzi/{id} -> 204 No Content
        HttpHeaders deleteHeaders = new HttpHeaders();
        deleteHeaders.set("X-User-Role", "ROLE_PROCUREMENT");
        HttpEntity<Void> deleteEntity = new HttpEntity<>(deleteHeaders);

        ResponseEntity<Void> deleteResponse = restTemplate.exchange(
                getBaseUrl() + "/comenzi/" + comandaId,
                HttpMethod.DELETE,
                deleteEntity,
                Void.class);
        assertEquals(HttpStatus.NO_CONTENT, deleteResponse.getStatusCode());

        // 7. GET /api/comenzi/{idInexistent} -> 404 Not Found (RFC 7807 ProblemDetail)
        ResponseEntity<String> notFoundResponse = restTemplate.exchange(
                getBaseUrl() + "/comenzi/" + UUID.randomUUID(),
                HttpMethod.GET,
                jsonEntity,
                String.class);
        assertEquals(HttpStatus.NOT_FOUND, notFoundResponse.getStatusCode());
        assertNotNull(notFoundResponse.getBody());
        assertTrue(notFoundResponse.getBody().contains("Resursa negasita")
                || notFoundResponse.getBody().contains("Not Found"));
    }

    @Test
    @DisplayName("RestTemplate: GET /api/facturi/scadente returneaza HTTP 200 OK")
    void testGetFacturiScadenteWithRestTemplate() {
        HttpHeaders headers = new HttpHeaders();
        headers.set("Accept", MediaType.APPLICATION_JSON_VALUE);
        headers.set("X-User-Role", "ROLE_FINANCE");
        HttpEntity<Void> requestEntity = new HttpEntity<>(headers);

        ResponseEntity<String> response = restTemplate.exchange(
                getBaseUrl() + "/facturi/scadente",
                HttpMethod.GET,
                requestEntity,
                String.class);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertNotNull(response.getBody());
        assertTrue(response.getHeaders().getContentType().includes(MediaType.APPLICATION_JSON));
    }

    @Test
    @DisplayName("RestTemplate: GET /api/facturi/scadente cu parametrul ?format=xml returneaza XML")
    void testGetFacturiScadenteXmlWithRestTemplate() {
        HttpHeaders headers = new HttpHeaders();
        headers.set("X-User-Role", "ROLE_FINANCE");
        HttpEntity<Void> requestEntity = new HttpEntity<>(headers);

        ResponseEntity<String> response = restTemplate.exchange(
                getBaseUrl() + "/facturi/scadente?format=xml",
                HttpMethod.GET,
                requestEntity,
                String.class);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertNotNull(response.getBody());
        assertTrue(response.getHeaders().getContentType().includes(MediaType.APPLICATION_XML));
    }

    @Test
    @DisplayName("RestTemplate: GET /api/comenzi/rapoarte/otif returneaza raportul OTIF cu HTTP 200")
    void testGetComenziCollectionWithRestTemplate() {
        HttpHeaders headers = new HttpHeaders();
        headers.set("X-User-Role", "ROLE_PROCUREMENT");
        HttpEntity<Void> requestEntity = new HttpEntity<>(headers);

        ResponseEntity<String> response = restTemplate.exchange(
                getBaseUrl() + "/comenzi/rapoarte/otif",
                HttpMethod.GET,
                requestEntity,
                String.class);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertNotNull(response.getBody());
    }
}
