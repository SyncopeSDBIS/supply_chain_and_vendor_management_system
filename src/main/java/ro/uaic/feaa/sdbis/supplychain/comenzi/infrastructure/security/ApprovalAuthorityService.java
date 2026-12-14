package ro.uaic.feaa.sdbis.supplychain.comenzi.infrastructure.security;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.stereotype.Service;
import ro.uaic.feaa.sdbis.supplychain.comenzi.application.security.IApprovalAuthorityService;
import ro.uaic.feaa.sdbis.supplychain.comenzi.domain.policy.PoliticaAprobareComanda.NivelAprobare;
import ro.uaic.feaa.sdbis.supplychain.securitate.RoleConstants;

import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.UUID;

/**
 * Dedicated service for resolving order approval authority from security context.
 * Centralizes mapping between Spring Security (JWT) roles and DDD domain approval levels.
 */
@Service
public class ApprovalAuthorityService implements IApprovalAuthorityService {

    public UUID extrageUtilizatorId(Authentication auth) {
        if (auth == null) {
            return null;
        }
        String name = auth.getName();
        if (name == null || name.isBlank()) {
            return null;
        }
        try {
            return UUID.fromString(name);
        } catch (IllegalArgumentException ignored) {
            return UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.UTF_8));
        }
    }

    public NivelAprobare determinaNivelAprobare(Collection<? extends GrantedAuthority> authorities) {
        if (authorities == null || authorities.isEmpty()) {
            return null;
        }
        NivelAprobare maxNivel = null;
        for (GrantedAuthority ga : authorities) {
            String role = ga.getAuthority();
            if (role == null) continue;
            role = role.trim().toUpperCase();
            if (RoleConstants.ROLE_ADMIN.equals(role)) {
                return NivelAprobare.DIRECTOR_GENERAL;
            }
            if (RoleConstants.ROLE_PROCUREMENT.equals(role)) {
                if (maxNivel == null || maxNivel.getRang() < NivelAprobare.MANAGER_DEPARTAMENT.getRang()) {
                    maxNivel = NivelAprobare.MANAGER_DEPARTAMENT;
                }
            }
        }
        return maxNivel;
    }
}

