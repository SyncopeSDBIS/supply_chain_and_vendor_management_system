package ro.uaic.feaa.sdbis.supplychain.securitate;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ro.uaic.feaa.sdbis.supplychain.shared.dto.PagedResponse;

import java.util.List;
import java.util.Locale;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Application service implementing user account lifecycle operations.
 */
@Service
public class UtilizatorService implements IUtilizatorService {

    private static final Set<String> ALLOWED_ROLES = RoleConstants.ALLOWED_ROLES;

    private final UserAccountRepository userRepo;

    public UtilizatorService(UserAccountRepository userRepo) {
        this.userRepo = userRepo;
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
            throw new IllegalArgumentException("Rolul este obligatoriu.");
        }
        String normalizedRole = rol.trim().toUpperCase(Locale.ROOT);
        if (!normalizedRole.startsWith("ROLE_")) {
            normalizedRole = "ROLE_" + normalizedRole;
        }
        if (!ALLOWED_ROLES.contains(normalizedRole)) {
            throw new IllegalArgumentException("Rol invalid sau nepermis: " + normalizedRole);
        }
        UserAccountEntity user = userRepo.findById(id)
                .orElseThrow(() -> new NoSuchElementException("Utilizatorul nu a fost gasit: " + id));
        user.setRol(normalizedRole);
        userRepo.save(user);
        return UtilizatorDTO.from(user);
    }

    @Override
    @Transactional
    public UtilizatorDTO actualizeazaStatus(UUID id, boolean activ) {
        UserAccountEntity user = userRepo.findById(id)
                .orElseThrow(() -> new NoSuchElementException("Utilizatorul nu a fost gasit: " + id));
        user.setActiv(activ);
        userRepo.save(user);
        return UtilizatorDTO.from(user);
    }
}
