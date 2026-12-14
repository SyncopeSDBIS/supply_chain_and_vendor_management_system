package ro.uaic.feaa.sdbis.supplychain.securitate.dto;

import jakarta.validation.constraints.NotBlank;
import java.io.Serializable;

/**
 * Request payload for refreshing an authentication token (FIX REST-FAZA-3).
 */
public record RefreshTokenRequest(
        @NotBlank(message = "Refresh token-ul este obligatoriu")
        String refreshToken
) implements Serializable {}
