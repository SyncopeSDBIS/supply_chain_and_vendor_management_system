package ro.uaic.feaa.sdbis.supplychain.securitate;

import java.util.Locale;
import java.util.Set;

/**
 * Single source of truth for canonical RBAC roles across the Supply Chain ERP platform.
 */
public final class RoleConstants {

    public static final String ADMIN = "ADMIN";
    public static final String PROCUREMENT = "PROCUREMENT";
    public static final String FINANCE = "FINANCE";
    public static final String QUALITY = "QUALITY";
    public static final String WAREHOUSE = "WAREHOUSE";

    public static final String ROLE_ADMIN = "ROLE_ADMIN";
    public static final String ROLE_PROCUREMENT = "ROLE_PROCUREMENT";
    public static final String ROLE_FINANCE = "ROLE_FINANCE";
    public static final String ROLE_QUALITY = "ROLE_QUALITY";
    public static final String ROLE_WAREHOUSE = "ROLE_WAREHOUSE";

    public static final Set<String> ALLOWED_ROLES = Set.of(
            ROLE_ADMIN,
            ROLE_PROCUREMENT,
            ROLE_FINANCE,
            ROLE_QUALITY,
            ROLE_WAREHOUSE
    );

    public static final Set<String> PUBLIC_REGISTRATION_ROLES = Set.of(
            ROLE_PROCUREMENT
    );

    private RoleConstants() {
    }

    public static String normalize(String rawRole) {
        if (rawRole == null || rawRole.isBlank()) {
            return null;
        }
        String normalized = rawRole.trim().toUpperCase(Locale.ROOT);
        if (!normalized.startsWith("ROLE_")) {
            normalized = "ROLE_" + normalized;
        }
        return normalized;
    }

    public static boolean isAllowed(String role) {
        String normalized = normalize(role);
        return normalized != null && ALLOWED_ROLES.contains(normalized);
    }

    public static boolean isAdmin(String role) {
        return ROLE_ADMIN.equals(normalize(role));
    }
}
