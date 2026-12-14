package ro.uaic.feaa.sdbis.supplychain.calitate.infrastructure;

import org.springframework.stereotype.Repository;
import ro.uaic.feaa.sdbis.supplychain.calitate.domain.NCRRepo;
import ro.uaic.feaa.sdbis.supplychain.calitate.domain.RaportNeconformitate;
import ro.uaic.feaa.sdbis.supplychain.calitate.domain.StareNCR;
import ro.uaic.feaa.sdbis.supplychain.shared.AbstractRepositoryJPA;
import ro.uaic.feaa.sdbis.supplychain.shared.IdFurnizor;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.Collections;

@Repository
public class NCRRepoJPA extends AbstractRepositoryJPA<RaportNeconformitate, UUID> implements NCRRepo {
    public NCRRepoJPA() {
        super(RaportNeconformitate.class);
    }

    @Override
    public List<RaportNeconformitate> findNCR(IdFurnizor furnizorId, StareNCR stare, int page, int size) {
        StringBuilder jpql = new StringBuilder("SELECT n FROM RaportNeconformitate n WHERE 1=1");
        if (furnizorId != null) {
            jpql.append(" AND n.furnizorId = :fId");
        }
        if (stare != null) {
            jpql.append(" AND n.stareNCR = :stare");
        }

        var query = em.createQuery(jpql.toString(), RaportNeconformitate.class);
        if (furnizorId != null) {
            query.setParameter("fId", furnizorId);
        }
        if (stare != null) {
            query.setParameter("stare", stare);
        }
        query.setFirstResult(Math.max(0, page) * Math.max(1, size));
        query.setMaxResults(Math.max(1, size));
        return query.getResultList();
    }

    @Override
    public long countNCR(IdFurnizor furnizorId, StareNCR stare) {
        StringBuilder jpql = new StringBuilder("SELECT COUNT(n) FROM RaportNeconformitate n WHERE 1=1");
        if (furnizorId != null) {
            jpql.append(" AND n.furnizorId = :fId");
        }
        if (stare != null) {
            jpql.append(" AND n.stareNCR = :stare");
        }
        var query = em.createQuery(jpql.toString(), Long.class);
        if (furnizorId != null) {
            query.setParameter("fId", furnizorId);
        }
        if (stare != null) {
            query.setParameter("stare", stare);
        }
        Long count = query.getSingleResult();
        return count != null ? count : 0L;
    }

    @Override
    public Map<StareNCR, Long> countGroupByStare() {
        List<Object[]> rows = em.createQuery(
                "SELECT n.stareNCR, COUNT(n) FROM RaportNeconformitate n GROUP BY n.stareNCR",
                Object[].class).getResultList();
        Map<StareNCR, Long> result = new EnumMap<>(StareNCR.class);
        for (Object[] row : rows) {
            if (row[0] instanceof StareNCR stare && row[1] instanceof Number count) {
                result.put(stare, count.longValue());
            }
        }
        return result;
    }

    @Override
    public List<RaportNeconformitate> findByFurnizorIds(List<IdFurnizor> furnizorIds) {
        if (furnizorIds == null || furnizorIds.isEmpty()) {
            return Collections.emptyList();
        }
        return em.createQuery("SELECT n FROM RaportNeconformitate n WHERE n.furnizorId IN (:fIds)", RaportNeconformitate.class)
            .setParameter("fIds", furnizorIds)
            .getResultList();
    }
}
