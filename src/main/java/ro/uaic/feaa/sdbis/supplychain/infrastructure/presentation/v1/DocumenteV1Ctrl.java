package ro.uaic.feaa.sdbis.supplychain.infrastructure.presentation.v1;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import ro.uaic.feaa.sdbis.supplychain.infrastructure.presentation.DocumentMetadataResponse;
import ro.uaic.feaa.sdbis.supplychain.shared.DocumentAtasatEntity;
import ro.uaic.feaa.sdbis.supplychain.shared.DocumentStorageService;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

/**
 * Enterprise Canonical Document Management REST Controller (V1).
 * Secured DMS endpoints with strict DevSecOps controls (DoS, Path Traversal, Magic-Byte & MIME Validation).
 */
@RestController
@RequestMapping("/api/v1/documente")
@Tag(name = "Documente V1", description = "Management documente atasate DMS (REST Canonical V1)")
@PreAuthorize("hasAnyRole('ADMIN', 'PROCUREMENT', 'FINANCE', 'QUALITY', 'WAREHOUSE')")
public class DocumenteV1Ctrl {

    private final DocumentStorageService documentStorageService;

    public DocumenteV1Ctrl(DocumentStorageService documentStorageService) {
        this.documentStorageService = documentStorageService;
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Incarca un document atasat unei entitati de business")
    public ResponseEntity<DocumentMetadataResponse> incarcaDocument(
            @RequestParam("fisier") MultipartFile fisier,
            @RequestParam("tipDocument") String tipDocument,
            @RequestParam("referintaId") UUID referintaId) {

        if (fisier == null || fisier.isEmpty()) {
            throw new IllegalArgumentException("Fisierul incarcat este gol");
        }

        // 1. Validare dimensiune maxima inainte de citire (protectie DoS / Heap Exhaustion)
        if (fisier.getSize() > DocumentStorageService.MAX_FILE_SIZE_BYTES) {
            throw new IllegalArgumentException("Dimensiunea fisierului depaseste limita maxima admisa de 15 MB");
        }

        try {
            DocumentAtasatEntity doc = documentStorageService.salveazaDocumentValidat(
                    tipDocument,
                    referintaId,
                    fisier.getOriginalFilename(),
                    fisier.getContentType(),
                    fisier.getBytes()
            );

            return ResponseEntity.created(URI.create("/api/v1/documente/" + doc.getId())).body(new DocumentMetadataResponse(
                    doc.getId(),
                    doc.getTipDocument(),
                    doc.getReferintaId(),
                    doc.getNumeFisier(),
                    doc.getTipContinut(),
                    doc.getDimensiuneBytes(),
                    doc.getDataIncarcare()
            ));
        } catch (IOException e) {
            throw new IllegalStateException("Eroare la citirea continutului fisierului incarcat: " + e.getMessage(), e);
        }
    }

    @GetMapping("/{id}")
    @Operation(summary = "Descarca fisierul binar al documentului atasat")
    public ResponseEntity<byte[]> descarcaDocument(@PathVariable UUID id) {
        return documentStorageService.gasesteDupaIdCuVerificareAcces(id)
                .map(doc -> {
                    ContentDisposition contentDisposition = ContentDisposition.attachment()
                            .filename(doc.getNumeFisier(), StandardCharsets.UTF_8)
                            .build();
                    return ResponseEntity.ok()
                            .headers(headers -> {
                                headers.setContentDisposition(contentDisposition);
                                headers.set("Content-Security-Policy", "sandbox");
                                headers.set("X-Content-Type-Options", "nosniff");
                            })
                            .contentType(MediaType.parseMediaType(doc.getTipContinut()))
                            .body(doc.getContinut());
                })
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @GetMapping("/referinta/{referintaId}")
    @Operation(summary = "Listeaza metadatele documentelor atasate pentru o referinta de business")
    public ResponseEntity<List<DocumentMetadataResponse>> gasesteDocumenteReferinta(@PathVariable UUID referintaId) {
        var docList = documentStorageService.listeazaMetadateDupaReferintaCuVerificareAcces(referintaId);
        List<DocumentMetadataResponse> result = docList.stream().map(doc -> new DocumentMetadataResponse(
                doc.getId(),
                doc.getTipDocument(),
                doc.getReferintaId(),
                doc.getNumeFisier(),
                doc.getTipContinut(),
                doc.getDimensiuneBytes(),
                doc.getDataIncarcare()
        )).toList();
        return ResponseEntity.ok(result);
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Sterge un document atasat")
    public ResponseEntity<Void> stergeDocument(@PathVariable UUID id) {
        documentStorageService.stergeDocumentCuVerificareAcces(id);
        return ResponseEntity.noContent().build();
    }
}
