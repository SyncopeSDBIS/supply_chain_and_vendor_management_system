package ro.uaic.feaa.sdbis.supplychain.securitate;

import java.time.Instant;
import java.util.UUID;

public record UtilizatorDTO(
    UUID id,
    String username,
    String email,
    String fullName,
    String rol,
    boolean activ,
    Instant createdAt
) {
    public static UtilizatorDTO from(UserAccountEntity u) {
        return new UtilizatorDTO(
            u.getId(),
            u.getUsername(),
            u.getEmail(),
            u.getFullName(),
            u.getRol(),
            u.isActiv(),
            u.getCreatedAt()
        );
    }
}
