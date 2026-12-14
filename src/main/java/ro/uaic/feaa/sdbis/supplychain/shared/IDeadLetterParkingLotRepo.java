package ro.uaic.feaa.sdbis.supplychain.shared;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Port for managing and persisting failed messages from Dead-Letter Queue (AMQP-AUDIT-06).
 */
public interface IDeadLetterParkingLotRepo {
    void salveazaMesajEsuat(DeadLetterMessageEntity entity);
    Optional<DeadLetterMessageEntity> gasesteDupaId(UUID id);
    List<DeadLetterMessageEntity> gasesteToateNeprocesate();
    List<DeadLetterMessageEntity> findAll();
    List<DeadLetterMessageEntity> findPaged(boolean doarActive, int page, int size);
    long count(boolean doarActive);
    DeadLetterMessageEntity save(DeadLetterMessageEntity entity);
}
