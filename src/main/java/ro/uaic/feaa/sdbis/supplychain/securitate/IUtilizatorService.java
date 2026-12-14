package ro.uaic.feaa.sdbis.supplychain.securitate;

import ro.uaic.feaa.sdbis.supplychain.shared.dto.PagedResponse;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Port for administrative user account queries and lifecycle mutations.
 */
public interface IUtilizatorService {
    List<UtilizatorDTO> listeazaUtilizatori();
    PagedResponse<UtilizatorDTO> listeazaUtilizatoriPaged(int page, int size);
    Optional<UtilizatorDTO> obtineUtilizator(UUID id);
    UtilizatorDTO actualizeazaRol(UUID id, String rol);
    UtilizatorDTO actualizeazaStatus(UUID id, boolean activ);
}
