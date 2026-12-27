package ec.amaicoin.domain.repository;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

/** Spring Data la encuentra por su nombre y la usa en todos los repositorios que extienden {@link SavingRepository}. */
class SavingRepositoryImpl<T> implements SavingRepository<T> {

    @PersistenceContext
    private EntityManager em;

    @Override
    public T save(T entity) {
        // Lo pendiente va primero. Hibernate enviaría los INSERT antes que los UPDATE y los DELETE, y la base rechaza una
        // sesión nueva si la anterior no está rotada (AP020), y una prenda si la que lleva sigue puesta (AP007).
        em.flush();
        if (!em.contains(entity)) {
            em.persist(entity);
            em.flush();
        }
        em.refresh(entity);
        return entity;
    }
}
