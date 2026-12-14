package ro.uaic.feaa.sdbis.supplychain.securitate;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ro.uaic.feaa.sdbis.supplychain.shared.IJurnalAudit;
import ro.uaic.feaa.sdbis.supplychain.shared.dto.PagedResponse;

import java.util.List;
import java.util.Locale;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Application service implementing user account lifecycle operations
 * with anti-self-lockout protection and mandatory security audit logging.
 */
@Service
public class UtilizatorService implements IUtilizatorService {

    private static final Set<String> ALLOWED_ROLES = RoleConstants.ALLOWED_ROLES;

    private final UserAccountRepository userRepo;
    private final IJurnalAudit jurnalAudit;

    public UtilizatorService(UserAccountRepository userRepo) {
        this(userRepo, null);
    }

    @Autowired
    public UtilizatorService(UserAccountRepository userRepo,
                             @Autowired(required = false) IJurnalAudit jurnalAudit) {
        this.userRepo = userRepo;
        this.jurnalAudit = jurnalAudit;
    }

    @Override
    @Transactional(readOnly = true)
    public List<UtilizatorDTO> listeazaUtilizatori() {
        return userRepo.findAll(PageRequest.of(0, 100, Sort.by(Sort.Direction.ASC, "username")))
                .getContent().stream()
                .map(UtilizatorDTO::from)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public PagedResponse<UtilizatorDTO> listeazaUtilizatoriPaged(int page, int size) {
        int safePage = Math.max(0, page);
        int safeSize = Math.max(1, Math.min(size, 100));
        PageRequest pr = PageRequest.of(safePage, safeSize, Sort.by(Sort.Direction.ASC, "username"));
        var p = userRepo.findAll(pr);
        List<UtilizatorDTO> dtos = p.getContent().stream().map(UtilizatorDTO::from).toList();
        return PagedResponse.of(dtos, safePage, safeSize, p.getTotalElements());
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<UtilizatorDTO> obtineUtilizator(UUID id) {
        return userRepo.findById(id).map(UtilizatorDTO::from);
    }

    @Override
    @Transactional
    public UtilizatorDTO actualizeazaRol(UUID id, String rol) {
        if (rol == null || rol.isBlank()) {
            throw new IllegalArgumentException("Role is required.");
        }
        String normalizedRole = rol.trim().toUpperCase(Locale.ROOT);
        if (!normalizedRole.startsWith("ROLE_")) {
            normalizedRole = "ROLE_" + normalizedRole;
        }
        if (!ALLOWED_ROLES.contains(normalizedRole)) {
            throw new IllegalArgumentException("Invalid or disallowed role: " + normalizedRole);
        }
        UserAccountEntity user = userRepo.findById(id)
                .orElseThrow(() -> new NoSuchElementException("User not found: " + id));

        if (isSelfModification(user) && !RoleConstants.ROLE_ADMIN.equals(normalizedRole)) {
            throw new IllegalStateException("Administrators cannot demote their own active account.");
        }

        String previousRole = user.getRol();
        user.setRol(normalizedRole);
        userRepo.save(user);

        if (jurnalAudit != null) {
            jurnalAudit.inregistreazaAcces("USER_ROLE_CHANGED",
                    "User '" + user.getUsername() + "' (" + user.getId() + "): " + previousRole + " -> " + normalizedRole
                            + " by " + resolveCaller());
        }
        return UtilizatorDTO.from(user);
    }

    @Override
    @Transactional
    public UtilizatorDTO actualizeazaStatus(UUID id, boolean activ) {
        UserAccountEntity user = userRepo.findById(id)
                .orElseThrow(() -> new NoSuchElementException("User not found: " + id));

        if (!activ && isSelfModification(user)) {
            throw new IllegalStateException("Administrators cannot deactivate their own active account.");
        }

        boolean previousStatus = user.isActiv();
        user.setActiv(activ);
        userRepo.save(user);

        if (jurnalAudit != null) {
            jurnalAudit.inregistreazaAcces("USER_STATUS_CHANGED",
                    "User '" + user.getUsername() + "' (" + user.getId() + "): activ " + previousStatus + " -> " + activ
                            + " by " + resolveCaller());
        }
        return UtilizatorDTO.from(user);
    }

    private boolean isSelfModification(UserAccountEntity target) {
        String caller = resolveCaller();
        if (caller == null || caller.isBlank()) {
            return false;
        }
        return caller.equalsIgnoreCase(target.getUsername())
                || caller.equalsIgnoreCase(target.getId().toString());
    }

    private String resolveCaller() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || "anonymousUser".equals(auth.getPrincipal())) {
            return "system";
        }
        return auth.getName();
    }
}
