package ro.uaic.feaa.sdbis.supplychain.shared;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.nio.file.Paths;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Serviciu de gestiune a documentelor si atasamentelor (DMS) din cadrul fluxurilor P2P.
 * Include control de proprietate IDOR/BOLA (HIGH-05).
 */
@Service
public class DocumentStorageService {

    private static final Logger log = LoggerFactory.getLogger(DocumentStorageService.class);

    public static final long MAX_FILE_SIZE_BYTES = 15L * 1024 * 1024; // 15 MB
    private static final Set<String> EXTENSII_PERMISE = Set.of("pdf", "png", "jpg", "jpeg", "docx", "xml");
    private static final Map<String, Set<String>> ALLOWED_MIME_BY_EXTENSION = Map.of(
            "pdf", Set.of("application/pdf"),
            "png", Set.of("image/png"),
            "jpg", Set.of("image/jpeg", "image/jpg"),
            "jpeg", Set.of("image/jpeg", "image/jpg"),
            "docx", Set.of("application/vnd.openxmlformats-officedocument.wordprocessingml.document", "application/zip"),
            "xml", Set.of("application/xml", "text/xml")
    );
    private static final Map<String, String> CANONICAL_MIME_BY_EXTENSION = Map.of(
            "pdf", "application/pdf",
            "png", "image/png",
            "jpg", "image/jpeg",
            "jpeg", "image/jpeg",
            "docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            "xml", "application/xml"
    );

    private static final Set<String> ADMIN_ROLES = Set.of("ROLE_ADMIN");
    private static final Set<String> READ_PRIVILEGED_ROLES = Set.of("ROLE_ADMIN");

    private final DocumentStorageRepository repo;

    public DocumentStorageService(DocumentStorageRepository repo) {
        this.repo = repo;
    }

    @Transactional
    public DocumentAtasatEntity salveazaDocumentValidat(String tipDocument,
                                                        UUID referintaId,
                                                        String originalFilename,
                                                        String declaredContentType,
                                                        byte[] continut) {
        if (continut == null || continut.length == 0) {
            throw new IllegalArgumentException("Fisierul incarcat este gol");
        }
        if (continut.length > MAX_FILE_SIZE_BYTES) {
            throw new IllegalArgumentException("Dimensiunea fisierului depaseste limita maxima admisa de 15 MB");
        }

        String rawName = (originalFilename != null) ? originalFilename : "document.bin";
        String baseName = Paths.get(rawName).getFileName().toString();
        String sanitizedFilename = baseName.replaceAll("[^a-zA-Z0-9._-]", "_");
        if (sanitizedFilename.isBlank()) {
            sanitizedFilename = "document_" + UUID.randomUUID() + ".bin";
        }

        String extension = "";
        int dotIdx = sanitizedFilename.lastIndexOf('.');
        if (dotIdx >= 0 && dotIdx < sanitizedFilename.length() - 1) {
            extension = sanitizedFilename.substring(dotIdx + 1).toLowerCase(Locale.ROOT);
        }
        if (!EXTENSII_PERMISE.contains(extension)) {
            throw new IllegalArgumentException("Tipul de fisier nu este permis. Extensii permise: " + EXTENSII_PERMISE);
        }

        validateMagicBytes(extension, continut);
        String resolvedContentType = validateAndResolveMimeType(extension, declaredContentType);
        return salveazaDocument(tipDocument, referintaId, sanitizedFilename, resolvedContentType, continut);
    }

    private void validateMagicBytes(String extension, byte[] bytes) {
        boolean valid = switch (extension) {
            case "pdf" -> bytes.length >= 4
                    && bytes[0] == '%' && bytes[1] == 'P' && bytes[2] == 'D' && bytes[3] == 'F';
            case "png" -> bytes.length >= 8
                    && (bytes[0] & 0xFF) == 0x89 && bytes[1] == 'P' && bytes[2] == 'N' && bytes[3] == 'G'
                    && bytes[4] == 0x0D && bytes[5] == 0x0A && bytes[6] == 0x1A && bytes[7] == 0x0A;
            case "jpg", "jpeg" -> bytes.length >= 3
                    && (bytes[0] & 0xFF) == 0xFF && (bytes[1] & 0xFF) == 0xD8 && (bytes[2] & 0xFF) == 0xFF;
            case "docx" -> bytes.length >= 4
                    && bytes[0] == 'P' && bytes[1] == 'K' && bytes[2] == 0x03 && bytes[3] == 0x04;
            case "xml" -> validateXmlMagicAndSafety(bytes);
            default -> false;
        };
        if (!valid) {
            throw new IllegalArgumentException(
                    "Continutul binar (magic bytes) nu corespunde extensiei declarate '." + extension + "'.");
        }
    }

    private boolean validateXmlMagicAndSafety(byte[] bytes) {
        String preview = new String(bytes, 0, Math.min(bytes.length, 4096), StandardCharsets.UTF_8);
        if (preview.startsWith("\uFEFF")) {
            preview = preview.substring(1);
        }
        String trimmed = preview.stripLeading();
        if (!trimmed.startsWith("<")) {
            return false;
        }
        String upper = trimmed.toUpperCase(Locale.ROOT);
        if (upper.contains("<!DOCTYPE") || upper.contains("<!ENTITY")) {
            throw new IllegalArgumentException("Documentele XML cu declaratii DOCTYPE/ENTITY (XXE) sunt strict interzise.");
        }
        return true;
    }

    private String validateAndResolveMimeType(String extension, String declaredContentType) {
        String canonical = CANONICAL_MIME_BY_EXTENSION.get(extension);
        if (declaredContentType == null || declaredContentType.isBlank()) {
            return canonical;
        }
        String normalizedMime = declaredContentType.split(";")[0].trim().toLowerCase(Locale.ROOT);
        Set<String> allowedMimes = ALLOWED_MIME_BY_EXTENSION.getOrDefault(extension, Set.of());
        if (!allowedMimes.contains(normalizedMime)) {
            throw new IllegalArgumentException(
                    "Tipul MIME declarat '" + normalizedMime + "' nu corespunde extensiei '." + extension + "'.");
        }
        return normalizedMime;
    }

    @Transactional
    public DocumentAtasatEntity salveazaDocument(String tipDocument, UUID referintaId, String numeFisier, String tipContinut, byte[] continut) {
        String caller = resolveOptionalCallerName();
        UUID id = UUID.randomUUID();
        DocumentAtasatEntity doc = new DocumentAtasatEntity(id, tipDocument, referintaId, numeFisier, tipContinut, continut, caller);
        DocumentAtasatEntity saved = repo.save(doc);
        log.info("[DMS] Attached document saved successfully: {} (Type: {}, Ref: {}, Owner: {}, Size: {} bytes)",
                id, tipDocument, referintaId, caller, doc.getDimensiuneBytes());
        return saved;
    }

    @Transactional(readOnly = true)
    public Optional<DocumentAtasatEntity> gasesteDupaId(UUID id) {
        Optional<DocumentAtasatEntity> doc = repo.findById(id);
        doc.ifPresent(d -> {
            if (d.getContinut() != null) {
                int ignored = d.getContinut().length;
            }
        });
        return doc;
    }

    @Transactional(readOnly = true)
    public Optional<DocumentAtasatEntity> gasesteDupaIdCuVerificareAcces(UUID id) {
        Optional<DocumentAtasatEntity> docOpt = gasesteDupaId(id);
        if (docOpt.isEmpty()) {
            return Optional.empty();
        }
        DocumentAtasatEntity doc = docOpt.get();
        validaAccesDocument(doc.getIncarcatDe(), doc.getTipDocument(), false);
        return Optional.of(doc);
    }

    @Transactional(readOnly = true)
    public List<DocumentAtasatEntity> gasesteDupaReferinta(UUID referintaId) {
        return repo.findByReferintaIdOrderByDataIncarcareDesc(referintaId);
    }

    @Transactional(readOnly = true)
    public List<DocumentMetadataView> listeazaMetadateDupaReferinta(UUID referintaId) {
        return repo.findMetadataByReferintaIdOrderByDataIncarcareDesc(referintaId);
    }

    @Transactional(readOnly = true)
    public List<DocumentMetadataView> listeazaMetadateDupaReferintaCuVerificareAcces(UUID referintaId) {
        Authentication auth = requireAuthenticatedCaller();
        List<DocumentMetadataView> allDocs = repo.findMetadataByReferintaIdOrderByDataIncarcareDesc(referintaId);
        if (allDocs.isEmpty() || hasAnyRole(auth, READ_PRIVILEGED_ROLES)) {
            return allDocs;
        }
        String caller = auth.getName();
        List<DocumentMetadataView> ownedDocs = allDocs.stream()
                .filter(d -> d.getIncarcatDe() == null || d.getIncarcatDe().equalsIgnoreCase(caller))
                .toList();
        if (ownedDocs.isEmpty()) {
            log.warn("[DMS IDOR Alert] Utilizatorul '{}' a incercat listarea documentelor pentru referinta '{}' apartinand altui utilizator.",
                    caller, referintaId);
            throw new AccessDeniedException("Acces interzis: Documentele pentru aceasta referinta apartin unui alt utilizator (IDOR).");
        }
        return ownedDocs;
    }

    @Transactional
    public void stergeDocument(UUID id) {
        repo.deleteById(id);
        log.info("[DMS] Documentul {} a fost sters", id);
    }

    @Transactional
    public void stergeDocumentCuVerificareAcces(UUID id) {
        DocumentAtasatEntity doc = repo.findById(id)
                .orElseThrow(() -> new NoSuchElementException("Documentul nu a fost gasit: " + id));
        validaAccesDocument(doc.getIncarcatDe(), doc.getTipDocument(), true);
        repo.deleteById(id);
        log.info("[DMS] Documentul {} a fost sters autorizat", id);
    }

    private void validaAccesDocument(String owner, String tipDocument, boolean requireDeletePrivilege) {
        Authentication auth = requireAuthenticatedCaller();
        if (hasAnyRole(auth, ADMIN_ROLES)) {
            return;
        }
        if (!requireDeletePrivilege && hasAnyRole(auth, READ_PRIVILEGED_ROLES)) {
            return;
        }
        String caller = auth.getName();
        if (owner != null && !owner.isBlank()) {
            if (!owner.equalsIgnoreCase(caller)) {
                log.warn("[DMS IDOR Alert] Utilizatorul '{}' a incercat acces ({}) la documentul detinut de '{}'.",
                        caller, requireDeletePrivilege ? "DELETE" : "READ", owner);
                throw new AccessDeniedException("Acces interzis: Documentul apartine unui alt utilizator (IDOR).");
            }
            return;
        }
        if (requireDeletePrivilege) {
            throw new AccessDeniedException("Acces interzis: Doar administratorii sau proprietarul pot sterge acest document.");
        }
        if (!isRoleCompatibleWithDocumentType(auth, tipDocument)) {
            throw new AccessDeniedException("Acces interzis: Rolul curent nu are drept de acces la documentele de tip " + tipDocument);
        }
    }

    private boolean isRoleCompatibleWithDocumentType(Authentication auth, String tipDocument) {
        if (tipDocument == null) {
            return true;
        }
        String upper = tipDocument.toUpperCase();
        if (upper.contains("FACTURA") || upper.contains("NIR") || upper.contains("ORDIN") || upper.contains("PLATA")) {
            return hasAnyRole(auth, Set.of("ROLE_FINANCE", "ROLE_WAREHOUSE"));
        }
        if (upper.contains("INSPECTIE") || upper.contains("NCR") || upper.contains("CERTIFICAT")) {
            return hasAnyRole(auth, Set.of("ROLE_QUALITY"));
        }
        return hasAnyRole(auth, Set.of("ROLE_PROCUREMENT", "ROLE_WAREHOUSE"));
    }

    private Authentication requireAuthenticatedCaller() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || "anonymousUser".equals(auth.getPrincipal())) {
            throw new AccessDeniedException("Autentificare obligatorie pentru accesarea documentelor.");
        }
        return auth;
    }

    private String resolveOptionalCallerName() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.isAuthenticated() && !"anonymousUser".equals(auth.getPrincipal())) {
            return auth.getName();
        }
        return null;
    }

    private boolean hasAnyRole(Authentication auth, Set<String> allowedRoles) {
        for (GrantedAuthority authority : auth.getAuthorities()) {
            if (authority != null && authority.getAuthority() != null
                    && allowedRoles.contains(authority.getAuthority().toUpperCase())) {
                return true;
            }
        }
        return false;
    }
}
