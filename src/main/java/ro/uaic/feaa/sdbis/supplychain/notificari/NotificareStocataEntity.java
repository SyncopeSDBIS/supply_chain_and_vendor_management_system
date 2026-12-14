package ro.uaic.feaa.sdbis.supplychain.notificari;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.io.Serializable;
import java.time.Instant;
import java.util.UUID;

/**
 * Persistent alert record stored in database so operational notifications survive restarts (HIGH-07).
 */
@Entity
@Table(name = "shared_notificari")
public class NotificareStocataEntity implements Serializable {
    private static final long serialVersionUID = 1L;

    @Id
    @Column(name = "id", nullable = false)
    private UUID id;

    @Column(name = "tip_alerta", nullable = false, length = 100)
    private String tipAlerta;

    @Column(name = "entitate_id")
    private UUID entitateId;

    @Column(name = "mesaj", nullable = false, length = 1000)
    private String mesaj;

    @Column(name = "nivel_severitate", nullable = false, length = 30)
    private String nivelSeveritate;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected NotificareStocataEntity() {}

    public NotificareStocataEntity(UUID id, String tipAlerta, UUID entitateId, String mesaj, String nivelSeveritate, Instant createdAt) {
        this.id = id;
        this.tipAlerta = tipAlerta;
        this.entitateId = entitateId;
        this.mesaj = mesaj;
        this.nivelSeveritate = nivelSeveritate;
        this.createdAt = createdAt;
    }

    public UUID getId() { return id; }
    public String getTipAlerta() { return tipAlerta; }
    public UUID getEntitateId() { return entitateId; }
    public String getMesaj() { return mesaj; }
    public String getNivelSeveritate() { return nivelSeveritate; }
    public Instant getCreatedAt() { return createdAt; }
}
