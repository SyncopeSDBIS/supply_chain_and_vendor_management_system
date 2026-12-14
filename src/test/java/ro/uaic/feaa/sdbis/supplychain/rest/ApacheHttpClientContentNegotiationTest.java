package ro.uaic.feaa.sdbis.supplychain.rest;

import org.apache.hc.client5.http.classic.methods.HttpDelete;
import org.apache.hc.client5.http.classic.methods.HttpGet;
import org.apache.hc.client5.http.classic.methods.HttpPost;
import org.apache.hc.client5.http.classic.methods.HttpPut;
import org.apache.hc.client5.http.entity.UrlEncodedFormEntity;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.apache.hc.client5.http.impl.classic.HttpClients;
import org.apache.hc.core5.http.ContentType;
import org.apache.hc.core5.http.io.entity.EntityUtils;
import org.apache.hc.core5.http.io.entity.StringEntity;
import org.apache.hc.core5.http.message.BasicNameValuePair;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import ro.uaic.feaa.sdbis.supplychain.calitate.domain.Furnizor;
import ro.uaic.feaa.sdbis.supplychain.calitate.domain.FurnizorRepo;
import ro.uaic.feaa.sdbis.supplychain.calitate.domain.Iban;
import ro.uaic.feaa.sdbis.supplychain.shared.IdFurnizor;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import org.springframework.test.context.TestPropertySource;
import ro.uaic.feaa.sdbis.supplychain.calitate.application.CalitateApplicationService;
import ro.uaic.feaa.sdbis.supplychain.calitate.domain.Email;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@TestPropertySource(properties = {
    "security.allow-anonymous-fallback=true",
    "security.mock-headers.enabled=true"
})
@DisplayName("Sprint 4 - Apache HttpClient 5 Dual Content-Negotiation Tests (JSON + XML & Full CRUD) (ADR-007, ADR-008)")
public class ApacheHttpClientContentNegotiationTest {

    @LocalServerPort
    private int port;

    @Autowired
    private CalitateApplicationService calitateAppService;

    private String getBaseUrl() {
        return "http://localhost:" + port + "/api";
    }

    private IdFurnizor createSupplierForTest() {
        return calitateAppService.inregistreazaFurnizor(
            "RO" + System.nanoTime(),
            "Furnizor HC Test SRL",
            null,
            Set.of(new Email("hc@furnizor.ro")),
            new Iban("RO98BTRL0000000000000001"),
            Set.of("MAT-01"),
            null
        );
    }

    @Test
    @DisplayName("Apache HttpClient 5: GET /api/facturi/scadente cu Accept application/json returneaza JSON")
    void testGetFacturiScadenteJson() throws Exception {
        try (CloseableHttpClient client = HttpClients.createDefault()) {
            HttpGet request = new HttpGet(getBaseUrl() + "/facturi/scadente");
            request.addHeader("Accept", "application/json");

            client.execute(request, response -> {
                assertEquals(200, response.getCode());
                String contentType = response.getHeader("Content-Type").getValue();
                assertTrue(contentType.contains("application/json"), "Content-Type trebuie sa fie application/json, a fost: " + contentType);
                String body = EntityUtils.toString(response.getEntity());
                assertNotNull(body);
                return null;
            });
        }
    }

    @Test
    @DisplayName("Apache HttpClient 5: Content Negotiation XML prin parametrul ?format=xml")
    void testContentNegotiationXmlParameter() throws Exception {
        try (CloseableHttpClient client = HttpClients.createDefault()) {
            HttpGet request = new HttpGet(getBaseUrl() + "/facturi/scadente?format=xml");

            client.execute(request, response -> {
                assertEquals(200, response.getCode());
                String contentType = response.getHeader("Content-Type").getValue();
                assertTrue(contentType.contains("xml"), "Content-Type trebuie sa suporte XML prin ?format=xml, a fost: " + contentType);
                return null;
            });
        }
    }

    @Test
    @DisplayName("Apache HttpClient 5: POST /api/facturi returneaza 201 Created si JSON payload")
    void testPostFacturaWithHttpClient() throws Exception {
        try (CloseableHttpClient client = HttpClients.createDefault()) {
            HttpPost post = new HttpPost(getBaseUrl() + "/facturi");
            post.addHeader("Accept", "application/json");
            post.setEntity(new UrlEncodedFormEntity(List.of(
                    new BasicNameValuePair("serie", "HC-FACT"),
                    new BasicNameValuePair("numar", String.valueOf(System.currentTimeMillis() % 100000)),
                    new BasicNameValuePair("dataEmitere", "2026-04-01"),
                    new BasicNameValuePair("dataScadenta", "2026-04-30"),
                    new BasicNameValuePair("comandaId", UUID.randomUUID().toString()),
                    new BasicNameValuePair("furnizorId", UUID.randomUUID().toString()),
                    new BasicNameValuePair("moneda", "EUR"),
                    new BasicNameValuePair("materialCod", "TABLA-02"),
                    new BasicNameValuePair("cantitate", "25.0"),
                    new BasicNameValuePair("unitate", "BUC"),
                    new BasicNameValuePair("pretUnitar", "120.0")
            )));

            client.execute(post, response -> {
                assertEquals(201, response.getCode());
                String body = EntityUtils.toString(response.getEntity());
                assertTrue(body.contains("facturaId"));
                assertTrue(body.contains("Inregistrata"));
                return null;
            });
        }
    }

    @Test
    @DisplayName("Apache HttpClient 5: PUT /api/furnizori/{id} updates supplier profile with HTTP 200")
    void testPutFurnizorWithHttpClient() throws Exception {
        IdFurnizor id = createSupplierForTest();
        try (CloseableHttpClient client = HttpClients.createDefault()) {
            HttpPut put = new HttpPut(getBaseUrl() + "/furnizori/" + id.getValue());
            put.addHeader("Content-Type", "application/json");
            put.setEntity(new StringEntity("{\"denumire\":\"Furnizor Modernizat HC\",\"iban\":\"RO98BTRL0000000000000009\"}", ContentType.APPLICATION_JSON));

            client.execute(put, response -> {
                assertEquals(200, response.getCode());
                return null;
            });
        }
    }

    @Test
    @DisplayName("Apache HttpClient 5: DELETE /api/furnizori/{id} returns 204 No Content")
    void testDeleteFurnizorWithHttpClient() throws Exception {
        IdFurnizor id = createSupplierForTest();
        try (CloseableHttpClient client = HttpClients.createDefault()) {
            HttpDelete delete = new HttpDelete(getBaseUrl() + "/furnizori/" + id.getValue());

            client.execute(delete, response -> {
                assertEquals(204, response.getCode());
                return null;
            });
        }
    }
}
