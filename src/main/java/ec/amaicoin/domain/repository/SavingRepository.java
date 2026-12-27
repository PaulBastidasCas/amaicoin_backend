package ec.amaicoin.domain.repository;

/** Se agrega a los repositorios de las tablas que Java sí escribe. */
public interface SavingRepository<T> {

    /**
     * Guarda una fila nueva, o los cambios de una leída en esta transacción, y la devuelve como quedó en la base: los
     * triggers completan fechas, versiones, precios y plazos.
     */
    T save(T entity);
}
