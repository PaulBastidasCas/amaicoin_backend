package ec.amaicoin.domain.repository.commerce;

import ec.amaicoin.domain.entity.commerce.Schedule;
import ec.amaicoin.domain.repository.ReadOnlyRepository;
import ec.amaicoin.domain.repository.SavingRepository;
import java.util.List;
import java.util.UUID;

public interface ScheduleRepository extends ReadOnlyRepository<Schedule, UUID>, SavingRepository<Schedule> {

    List<Schedule> findByLocationIdOrderByDayOfWeekAscStartTimeAsc(UUID locationId);
}
