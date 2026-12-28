package ec.amaicoin.domain.repository.commerce;

import ec.amaicoin.domain.entity.commerce.Location;
import ec.amaicoin.domain.repository.ReadOnlyRepository;
import ec.amaicoin.domain.repository.SavingRepository;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.Query;

public interface LocationRepository extends ReadOnlyRepository<Location, UUID>, SavingRepository<Location> {

    Slice<Location> findAllByOrderByName(Pageable page);

    @Query("select l from Location l where l.isActive = true order by l.name")
    List<Location> findActive();
}
