package ro.uaic.feaa.sdbis.supplychain.notificari;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Persistent JPA NotificationChannel ensuring operational alerts are durably stored in DB (HIGH-07).
 */
@Component
public class JpaNotificationChannel implements NotificariDispatcherService.NotificationChannel {

    private final NotificareStocataRepository repository;

    public JpaNotificationChannel(NotificareStocataRepository repository) {
        this.repository = repository;
    }

    @Override
    @Transactional
    public void send(NotificariDispatcherService.NotificareRecord notificare) {
        if (notificare == null) {
            return;
        }
        NotificareStocataEntity entity = new NotificareStocataEntity(
                notificare.notificareId(),
                notificare.tipAlerta(),
                notificare.entitateId(),
                notificare.mesaj(),
                notificare.nivelSeveritate(),
                notificare.timestamp()
        );
        repository.save(entity);
    }
}
