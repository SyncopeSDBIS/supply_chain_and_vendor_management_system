package ro.uaic.feaa.sdbis.supplychain.shared;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.util.List;
import java.util.Optional;

/**
 * Common JPA Infrastructure base repository providing EntityManager CRUD operations
 * with bounded default findAll() and explicit pagination support to prevent Heap Exhaustion.
 */
public abstract class AbstractRepositoryJPA<T, ID> {

    protected static final int DEFAULT_MAX_FIND_ALL_RESULTS = 1000;

    @PersistenceContext
    protected EntityManager em;

    private final Class<T> entityClass;

    protected AbstractRepositoryJPA(Class<T> entityClass) {
        this.entityClass = entityClass;
    }

    public void add(T entity) {
        em.persist(entity);
    }

    public T save(T entity) {
        if (!em.contains(entity)) {
            return em.merge(entity);
        }
        return entity;
    }

    public void delete(T entity) {
        em.remove(em.contains(entity) ? entity : em.merge(entity));
    }

    public Optional<T> findById(ID id) {
        return Optional.ofNullable(em.find(entityClass, id));
    }

    public List<T> findAll() {
        return em.createQuery("SELECT e FROM " + entityClass.getSimpleName() + " e", entityClass)
                 .setMaxResults(DEFAULT_MAX_FIND_ALL_RESULTS)
                 .getResultList();
    }

    public List<T> findAll(int page, int size) {
        int safePage = Math.max(0, page);
        int safeSize = Math.max(1, Math.min(size, DEFAULT_MAX_FIND_ALL_RESULTS));
        return em.createQuery("SELECT e FROM " + entityClass.getSimpleName() + " e", entityClass)
                 .setFirstResult(safePage * safeSize)
                 .setMaxResults(safeSize)
                 .getResultList();
    }
}
