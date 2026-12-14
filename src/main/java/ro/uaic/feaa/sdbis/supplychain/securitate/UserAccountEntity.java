package ro.uaic.feaa.sdbis.supplychain.securitate;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.io.Serializable;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "securitate_utilizatori")
public class UserAccountEntity implements Serializable {
    private static final long serialVersionUID = 1L;


    @Id
    @Column(name = "id", nullable = false)
    private UUID id;

    @Column(name = "username", nullable = false, unique = true, length = 50)
    private String username;

    @Column(name = "password_hash", nullable = false, length = 255)
    private String passwordHash;

    @Column(name = "email", nullable = false, unique = true, length = 100)
    private String email;

    @Column(name = "full_name", nullable = false, length = 100)
    private String fullName;

    @Column(name = "rol", nullable = false, length = 50)
    private String rol;

    @Column(name = "activ", nullable = false)
    private boolean activ = true;

    @Column(name = "failed_login_attempts", nullable = false)
    private int failedLoginAttempts = 0;

    @Column(name = "locked_until_epoch")
    private Long lockedUntilEpoch;

    @Version
    @Column(name = "version", nullable = false)
    private Long version = 0L;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    protected UserAccountEntity() {}

    public UserAccountEntity(UUID id, String username, String passwordHash, String email, String fullName, String rol) {
        this.id = id;
        this.username = username;
        this.passwordHash = passwordHash;
        this.email = email;
        this.fullName = fullName;
        this.rol = rol;
        this.activ = true;
        this.createdAt = Instant.now();
    }

    public UUID getId() {
        return id;
    }

    public String getUsername() {
        return username;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public void setPasswordHash(String passwordHash) {
        this.passwordHash = passwordHash;
    }

    public String getEmail() {
        return email;
    }

    public String getFullName() {
        return fullName;
    }

    public String getRol() {
        return rol;
    }

    public void setRol(String rol) {
        this.rol = rol;
    }

    public boolean isActiv() {
        return activ;
    }

    public void setActiv(boolean activ) {
        this.activ = activ;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Long getVersion() {
        return version;
    }

    public int getFailedLoginAttempts() {
        return failedLoginAttempts;
    }

    public Instant getLockedUntil() {
        return lockedUntilEpoch != null ? Instant.ofEpochSecond(lockedUntilEpoch) : null;
    }

    public boolean isLocked(Instant now) {
        return lockedUntilEpoch != null && lockedUntilEpoch > now.getEpochSecond();
    }

    public boolean recordFailedLogin(int maxAttempts, long lockoutDurationSeconds, Instant now) {
        long nowEpoch = now.getEpochSecond();
        if (lockedUntilEpoch != null && lockedUntilEpoch <= nowEpoch) {
            this.failedLoginAttempts = 0;
            this.lockedUntilEpoch = null;
        }
        this.failedLoginAttempts++;
        if (this.failedLoginAttempts >= maxAttempts) {
            this.lockedUntilEpoch = nowEpoch + lockoutDurationSeconds;
            return true;
        }
        return false;
    }

    public void resetFailedLoginAttempts() {
        this.failedLoginAttempts = 0;
        this.lockedUntilEpoch = null;
    }
}

