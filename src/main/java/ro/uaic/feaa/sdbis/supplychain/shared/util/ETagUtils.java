package ro.uaic.feaa.sdbis.supplychain.shared.util;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/**
 * Utility for HTTP ETag generation and RFC 7232 If-Match conditional evaluation (FIX REST-P1-03).
 */
public final class ETagUtils {

    private ETagUtils() {}

    public static String formatETag(Long version) {
        long v = version != null ? version : 0L;
        return "\"" + v + "\"";
    }

    public static void validateIfMatch(String ifMatchHeader, Long currentVersion) {
        if (ifMatchHeader == null || ifMatchHeader.isBlank() || "*".equals(ifMatchHeader.trim())) {
            return;
        }
        String clean = ifMatchHeader.replace("W/", "").replace("\"", "").trim();
        try {
            long clientVersion = Long.parseLong(clean);
            long actual = currentVersion != null ? currentVersion : 0L;
            if (clientVersion != actual) {
                throw new ResponseStatusException(HttpStatus.PRECONDITION_FAILED,
                        "ETag mismatch: resursa a fost modificata de un alt client (versiune curenta: " + actual + ", versiune trimisa in If-Match: " + clientVersion + ")");
            }
        } catch (NumberFormatException e) {
            throw new ResponseStatusException(HttpStatus.PRECONDITION_FAILED,
                    "Format invalid pentru header-ul If-Match: " + ifMatchHeader);
        }
    }
}
