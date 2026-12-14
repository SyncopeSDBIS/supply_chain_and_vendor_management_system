package ro.uaic.feaa.sdbis.supplychain.shared.dto;

import java.io.Serializable;
import java.util.List;

/**
 * Standard response DTO for bulk/batch REST operations (FIX REST-FAZA-3).
 */
public record BulkOperationResultDTO(
        int totalProcesate,
        int reusite,
        int esuate,
        List<String> mesaje) implements Serializable {

    public int resolveHttpStatusCode() {
        if (esuate == 0) {
            return 200;
        }
        return reusite == 0 ? 422 : 207;
    }
}
