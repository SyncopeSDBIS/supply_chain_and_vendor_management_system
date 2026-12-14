package ro.uaic.feaa.sdbis.supplychain.securitate;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

@Repository
public interface RevokedTokenRepository extends JpaRepository<RevokedTokenEntity, String> {

    boolean existsByJtiAndExpiresAtAfter(String jti, Instant now);

    @Modifying
    @Transactional
    @Query("DELETE FROM RevokedTokenEntity r WHERE r.expiresAt < :now")
    int deleteExpired(@Param("now") Instant now);
}
