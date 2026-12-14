package ro.uaic.feaa.sdbis.supplychain.comenzi.infrastructure;

import org.springframework.stereotype.Repository;
import ro.uaic.feaa.sdbis.supplychain.comenzi.domain.ComandaAprovizionare;
import ro.uaic.feaa.sdbis.supplychain.comenzi.domain.ComandaRepo;
import ro.uaic.feaa.sdbis.supplychain.comenzi.domain.StareComanda;
import ro.uaic.feaa.sdbis.supplychain.shared.AbstractRepositoryJPA;
import ro.uaic.feaa.sdbis.supplychain.shared.IdComanda;
import ro.uaic.feaa.sdbis.supplychain.shared.IdFurnizor;

import java.time.LocalDate;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

@Repository
public class ComandaRepoJPA extends AbstractRepositoryJPA<ComandaAprovizionare, IdComanda> implements ComandaRepo {

    public ComandaRepoJPA() {
        super(ComandaAprovizionare.class);
    }

    @Override
    public boolean existaNumarComanda(String numarComanda) {
        Long count = em.createQuery("SELECT COUNT(c) FROM ComandaAprovizionare c WHERE c.numarComanda = :nr", Long.class)
            .setParameter("nr", numarComanda)
            .getSingleResult();
        return count != null && count > 0;
    }

    @Override
    public List<ComandaAprovizionare> findByFurnizorId(IdFurnizor furnizorId) {
        if (furnizorId == null) {
            return em.createQuery("SELECT c FROM ComandaAprovizionare c ORDER BY c.dataComanda DESC", ComandaAprovizionare.class)
                    .setMaxResults(1000)
                    .getResultList();
        }
        return em.createQuery("SELECT c FROM ComandaAprovizionare c WHERE c.furnizorId = :fId ORDER BY c.dataComanda DESC", ComandaAprovizionare.class)
                .setParameter("fId", furnizorId)
                .getResultList();
    }

    @Override
    public List<ComandaAprovizionare> findComenzi(IdFurnizor furnizorId, StareComanda stare, int page, int size) {
        StringBuilder jpql = new StringBuilder("SELECT c FROM ComandaAprovizionare c WHERE 1=1");
        if (furnizorId != null) {
            jpql.append(" AND c.furnizorId = :fId");
        }
        if (stare != null) {
            jpql.append(" AND c.stareComanda = :stare");
        }
        jpql.append(" ORDER BY c.dataComanda DESC");

        var query = em.createQuery(jpql.toString(), ComandaAprovizionare.class);
        if (furnizorId != null) {
            query.setParameter("fId", furnizorId);
        }
        if (stare != null) {
            query.setParameter("stare", stare);
        }
        query.setFirstResult(Math.max(0, page) * Math.max(1, size));
        query.setMaxResults(Math.max(1, size));
        List<ComandaAprovizionare> comenzi = query.getResultList();

        if (!comenzi.isEmpty()) {
            em.createQuery("SELECT DISTINCT c FROM ComandaAprovizionare c LEFT JOIN FETCH c.linii WHERE c IN :comenzi", ComandaAprovizionare.class)
              .setParameter("comenzi", comenzi)
              .getResultList();
            em.createQuery("SELECT DISTINCT c FROM ComandaAprovizionare c LEFT JOIN FETCH c.loturi WHERE c IN :comenzi", ComandaAprovizionare.class)
              .setParameter("comenzi", comenzi)
              .getResultList();
        }
        return comenzi;
    }

    @Override
    public long countComenzi(IdFurnizor furnizorId, StareComanda stare) {
        StringBuilder jpql = new StringBuilder("SELECT COUNT(c) FROM ComandaAprovizionare c WHERE 1=1");
        if (furnizorId != null) {
            jpql.append(" AND c.furnizorId = :fId");
        }
        if (stare != null) {
            jpql.append(" AND c.stareComanda = :stare");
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
    public List<ComandaAprovizionare> findAllWithLiniiAndLoturi(IdFurnizor furnizorId) {
        // FIX DB-02: Two-phase query eliminates Hibernate HHH90003004 in-memory pagination warning
        StringBuilder jpqlIds = new StringBuilder("SELECT c.id FROM ComandaAprovizionare c");
        if (furnizorId != null) {
            jpqlIds.append(" WHERE c.furnizorId = :fId");
        }
        jpqlIds.append(" ORDER BY c.dataComanda DESC");

        var queryIds = em.createQuery(jpqlIds.toString(), IdComanda.class);
        if (furnizorId != null) {
            queryIds.setParameter("fId", furnizorId);
        }
        queryIds.setMaxResults(1000); // Production batch bound executed directly at SQL level
        List<IdComanda> ids = queryIds.getResultList();

        if (ids.isEmpty()) {
            return Collections.emptyList();
        }

        // Phase 2: Join fetch linii for bounded ID batch
        List<ComandaAprovizionare> comenzi = em.createQuery(
                "SELECT DISTINCT c FROM ComandaAprovizionare c LEFT JOIN FETCH c.linii WHERE c.id IN :ids ORDER BY c.dataComanda DESC",
                ComandaAprovizionare.class)
                .setParameter("ids", ids)
                .getResultList();

        // Phase 3: Join fetch loturi into the persistence context
        if (!comenzi.isEmpty()) {
            em.createQuery("SELECT DISTINCT c FROM ComandaAprovizionare c LEFT JOIN FETCH c.loturi WHERE c IN :comenzi", ComandaAprovizionare.class)
              .setParameter("comenzi", comenzi)
              .getResultList();
        }
        return comenzi;
    }

    @Override
    public Optional<ComandaAprovizionare> findByIdWithDetails(IdComanda id) {
        if (id == null) {
            return Optional.empty();
        }
        List<ComandaAprovizionare> result = em.createQuery(
                        "SELECT DISTINCT c FROM ComandaAprovizionare c LEFT JOIN FETCH c.linii WHERE c.id = :id",
                        ComandaAprovizionare.class)
                .setParameter("id", id)
                .getResultList();
        if (result.isEmpty()) {
            return Optional.empty();
        }
        em.createQuery("SELECT DISTINCT c FROM ComandaAprovizionare c LEFT JOIN FETCH c.loturi WHERE c.id = :id",
                        ComandaAprovizionare.class)
                .setParameter("id", id)
                .getResultList();
        em.createQuery("SELECT DISTINCT c FROM ComandaAprovizionare c LEFT JOIN FETCH c.expedieri WHERE c.id = :id",
                        ComandaAprovizionare.class)
                .setParameter("id", id)
                .getResultList();
        return Optional.of(result.get(0));
    }

    @Override
    public Optional<ComandaAprovizionare> findByCodLot(String codLot) {
        if (codLot == null || codLot.isBlank()) {
            return Optional.empty();
        }
        List<ComandaAprovizionare> result = em.createQuery(
                "SELECT DISTINCT c FROM ComandaAprovizionare c JOIN c.loturi l WHERE LOWER(l.codLot) = LOWER(:codLot)",
                ComandaAprovizionare.class)
                .setParameter("codLot", codLot.trim())
                .setMaxResults(1)
                .getResultList();
        if (!result.isEmpty()) {
            em.createQuery("SELECT DISTINCT c FROM ComandaAprovizionare c LEFT JOIN FETCH c.expedieri WHERE c IN :comenzi",
                            ComandaAprovizionare.class)
                    .setParameter("comenzi", result)
                    .getResultList();
        }
        return result.isEmpty() ? Optional.empty() : Optional.of(result.get(0));
    }

    @Override
    public List<ComandaAprovizionare> findComenziNeconfirmateInainteDe(StareComanda stare, LocalDate dataLimita) {
        return em.createQuery(
                "SELECT c FROM ComandaAprovizionare c WHERE c.stareComanda = :stare AND c.dataComanda < :dataLimita",
                ComandaAprovizionare.class)
                .setParameter("stare", stare)
                .setParameter("dataLimita", dataLimita)
                .getResultList();
    }
}
