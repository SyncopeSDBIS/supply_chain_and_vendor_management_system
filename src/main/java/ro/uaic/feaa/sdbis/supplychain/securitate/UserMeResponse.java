package ro.uaic.feaa.sdbis.supplychain.securitate;

import java.util.UUID;

/**
 * Typed DTO for GET /api/auth/me endpoint (FIX REST-01).
 */
public record UserMeResponse(
        UUID id,
        String username,
        String email,
        String fullName,
        String role
) {}
