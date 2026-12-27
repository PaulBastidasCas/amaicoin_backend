package ec.amaicoin.domain.repository.commerce;

import ec.amaicoin.domain.entity.commerce.Location;
import ec.amaicoin.domain.repository.ReadOnlyRepository;
import ec.amaicoin.domain.repository.SavingRepository;
import java.util.UUID;

public interface LocationRepository extends ReadOnlyRepository<Location, UUID>, SavingRepository<Location> {
}
