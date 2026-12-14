package ro.uaic.feaa.sdbis.supplychain.calitate.infrastructure;

import org.springframework.stereotype.Repository;
import ro.uaic.feaa.sdbis.supplychain.calitate.domain.InspectorCalitate;
import ro.uaic.feaa.sdbis.supplychain.calitate.domain.InspectorRepo;
import ro.uaic.feaa.sdbis.supplychain.shared.AbstractRepositoryJPA;

import java.util.Collections;
import java.util.List;
import java.util.UUID;

@Repository
public class InspectorRepoJPA extends AbstractRepositoryJPA<InspectorCalitate, UUID> implements InspectorRepo {
    public InspectorRepoJPA() {
        super(InspectorCalitate.class);
    }

    @Override
    public List<InspectorCalitate> findAllWithDetails() {
        List<InspectorCalitate> list = em.createQuery(
                "SELECT DISTINCT i FROM InspectorCalitate i LEFT JOIN FETCH i.certificari",
                InspectorCalitate.class
        ).getResultList();

        fetchDisponibilitate(list);
        return list;
    }

    @Override
    public List<InspectorCalitate> findInspectori(int page, int size) {
        int safePage = Math.max(0, page);
        int safeSize = Math.max(1, Math.min(size, 100));
        List<UUID> ids = em.createQuery(
                        "SELECT i.idInspector FROM InspectorCalitate i ORDER BY i.idInspector ASC",
                        UUID.class)
                .setFirstResult(safePage * safeSize)
                .setMaxResults(safeSize)
                .getResultList();
        if (ids.isEmpty()) {
            return Collections.emptyList();
        }
        List<InspectorCalitate> list = em.createQuery(
                        "SELECT DISTINCT i FROM InspectorCalitate i LEFT JOIN FETCH i.certificari WHERE i.idInspector IN :ids ORDER BY i.idInspector ASC",
                        InspectorCalitate.class)
                .setParameter("ids", ids)
                .getResultList();
        fetchDisponibilitate(list);
        return list;
    }

    private void fetchDisponibilitate(List<InspectorCalitate> list) {
        if (!list.isEmpty()) {
            em.createQuery(
                            "SELECT DISTINCT i FROM InspectorCalitate i LEFT JOIN FETCH i.disponibilitate WHERE i IN :inspectori",
                            InspectorCalitate.class)
                    .setParameter("inspectori", list)
                    .getResultList();
        }
    }

    @Override
    public long countInspectori() {
        Long count = em.createQuery("SELECT COUNT(i) FROM InspectorCalitate i", Long.class).getSingleResult();
        return count != null ? count : 0L;
    }
}
