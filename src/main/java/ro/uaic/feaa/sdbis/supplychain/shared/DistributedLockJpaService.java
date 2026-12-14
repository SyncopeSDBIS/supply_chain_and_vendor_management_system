package ro.uaic.feaa.sdbis.supplychain.shared;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/**
 * JPA/JDBC Distributed Lock implementation preventing concurrent scheduler execution
 * in medii distribuite / multi-container (Docker Swarm, Kubernetes).
 * Uses JdbcTemplate for atomic inserts preventing rollback-only marking on EntityManager.
 */
@Service
public class DistributedLockJpaService implements DistributedLockService {

    private static final Logger log = LoggerFactory.getLogger(DistributedLockJpaService.class);
    private final String nodeId = "node-" + UUID.randomUUID().toString().substring(0, 8);

    @PersistenceContext
    private EntityManager em;

    @Autowired(required = false)
    private JdbcTemplate jdbcTemplate;

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean tryLock(String lockName, Duration duration) {
        Instant now = Instant.now();
        Instant lockedUntil = now.plus(duration);

        try {
            // 1. Attempts to renew lock if expired
            int updated = em.createQuery(
                    "UPDATE DistributedLockEntity l SET l.lockedUntil = :newUntil, l.lockedBy = :nodeId " +
                    "WHERE l.lockName = :lockName AND l.lockedUntil < :now"
            )
            .setParameter("newUntil", lockedUntil)
            .setParameter("nodeId", nodeId)
            .setParameter("lockName", lockName)
            .setParameter("now", now)
            .executeUpdate();

            if (updated > 0) {
                log.debug("[DistributedLock] Lock '{}' successfully renewed by node {}", lockName, nodeId);
                return true;
            }

            // 2. FIX CONC-03: Safe atomic insert via JdbcTemplate to avoid Rollback-Only on EntityManager
            if (jdbcTemplate != null) {
                try {
                    int inserted = jdbcTemplate.update(
                            "INSERT INTO distributed_locks (lock_name, locked_until, locked_by) VALUES (?, ?, ?)",
                            lockName,
                            Timestamp.from(lockedUntil),
                            nodeId
                    );
                    if (inserted > 0) {
                        log.debug("[DistributedLock] Lock '{}' atomically created and acquired by node {}", lockName, nodeId);
                        return true;
                    }
                } catch (DataIntegrityViolationException ex) {
                    log.debug("[DistributedLock] Lock '{}' is currently held by another node (concurrent conflict)", lockName);
                    return false;
                }
            } else {
                int inserted = em.createNativeQuery(
                        "INSERT INTO distributed_locks (lock_name, locked_until, locked_by) " +
                        "SELECT :lockName, :newUntil, :nodeId " +
                        "WHERE NOT EXISTS (SELECT 1 FROM distributed_locks WHERE lock_name = :lockName)"
                )
                .setParameter("lockName", lockName)
                .setParameter("newUntil", Timestamp.from(lockedUntil))
                .setParameter("nodeId", nodeId)
                .executeUpdate();

                if (inserted > 0) {
                    log.debug("[DistributedLock] Lock '{}' atomically created and acquired by node {}", lockName, nodeId);
                    return true;
                }
            }

            log.debug("[DistributedLock] Lock '{}' is currently held by another node", lockName);
            return false;
        } catch (Exception ex) {
            log.debug("[DistributedLock] Nu s-a putut obtine lock-ul '{}': {}", lockName, ex.getMessage());
            return false;
        }
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void releaseLock(String lockName) {
        try {
            if (jdbcTemplate != null) {
                jdbcTemplate.update(
                        "UPDATE distributed_locks SET locked_until = ? WHERE lock_name = ? AND locked_by = ?",
                        Timestamp.from(Instant.EPOCH),
                        lockName,
                        nodeId
                );
            } else {
                em.createQuery(
                        "UPDATE DistributedLockEntity l SET l.lockedUntil = :past " +
                        "WHERE l.lockName = :lockName AND l.lockedBy = :nodeId"
                )
                .setParameter("past", Instant.EPOCH)
                .setParameter("lockName", lockName)
                .setParameter("nodeId", nodeId)
                .executeUpdate();
            }
            log.debug("[DistributedLock] Lock '{}' eliberat de {}", lockName, nodeId);
        } catch (Exception e) {
            log.warn("[DistributedLock] Error releasing lock '{}': {}", lockName, e.getMessage());
        }
    }
}
