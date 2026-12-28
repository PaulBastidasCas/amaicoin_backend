package ec.amaicoin.commerce.shift.application;

import ec.amaicoin.commerce.shift.infrastructure.UpcomingTurn;
import ec.amaicoin.commerce.shift.infrastructure.UpcomingTurnReader;
import ec.amaicoin.domain.repository.commerce.LocationRepository;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Lo que cualquiera ve antes de pedir: las escuelas y sus próximos turnos. */
@Service
@Transactional(readOnly = true)
public class LocationService {

    public record LocationSummary(UUID id, String name, String address) {
    }

    private final LocationRepository escuelas;
    private final UpcomingTurnReader turnos;

    public LocationService(LocationRepository escuelas, UpcomingTurnReader turnos) {
        this.escuelas = escuelas;
        this.turnos = turnos;
    }

    public List<LocationSummary> activeLocations() {
        return escuelas.findActive().stream()
                .map(escuela -> new LocationSummary(escuela.getId(), escuela.getName(), escuela.getAddress())).toList();
    }

    public List<UpcomingTurn> upcomingTurns(UUID locationId) {
        return turnos.findByLocation(locationId);
    }
}
