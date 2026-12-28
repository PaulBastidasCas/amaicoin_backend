package ec.amaicoin.domain.repository.commerce;

import ec.amaicoin.domain.entity.commerce.ServiceException;
import ec.amaicoin.domain.repository.ReadOnlyRepository;
import ec.amaicoin.domain.repository.SavingRepository;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;

public interface ServiceExceptionRepository
        extends ReadOnlyRepository<ServiceException, UUID>, SavingRepository<ServiceException> {

    Slice<ServiceException> findByServiceDayGreaterThanEqualOrderByServiceDay(LocalDate day, Pageable page);

    void delete(ServiceException serviceException);
}
