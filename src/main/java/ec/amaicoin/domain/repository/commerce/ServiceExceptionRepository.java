package ec.amaicoin.domain.repository.commerce;

import ec.amaicoin.domain.entity.commerce.ServiceException;
import ec.amaicoin.domain.repository.ReadOnlyRepository;
import ec.amaicoin.domain.repository.SavingRepository;
import java.util.UUID;

public interface ServiceExceptionRepository
        extends ReadOnlyRepository<ServiceException, UUID>, SavingRepository<ServiceException> {

    void delete(ServiceException serviceException);
}
