package ec.amaicoin.domain.repository;

import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.repository.NoRepositoryBean;
import org.springframework.data.repository.Repository;

/**
 * Lo que ofrece todo repositorio: leer. Las tablas que escribe la base no tienen {@code save} ni {@code delete}, y no
 * hay un {@code findAll()} sin página que traiga la tabla entera.
 */
@NoRepositoryBean
public interface ReadOnlyRepository<T, ID> extends Repository<T, ID> {

    Optional<T> findById(ID id);

    boolean existsById(ID id);

    Page<T> findAll(Pageable pageable);

    long count();
}
