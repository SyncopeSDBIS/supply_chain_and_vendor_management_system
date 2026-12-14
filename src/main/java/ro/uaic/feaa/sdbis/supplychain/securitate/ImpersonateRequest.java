package ro.uaic.feaa.sdbis.supplychain.securitate;

import jakarta.validation.constraints.NotBlank;

/**
 * DTO for switching/impersonating active user role context in testing and multi-role operations.
 */
public record ImpersonateRequest(
    @NotBlank(message = "Rolul tinta este obligatoriu")
    String targetRole
) {}
