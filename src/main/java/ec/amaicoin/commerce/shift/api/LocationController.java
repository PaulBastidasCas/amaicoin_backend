package ec.amaicoin.commerce.shift.api;

import ec.amaicoin.commerce.shift.application.LocationService;
import ec.amaicoin.commerce.shift.application.LocationService.LocationSummary;
import ec.amaicoin.commerce.shift.infrastructure.UpcomingTurn;
import java.util.List;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/public/locations")
public class LocationController {

    private final LocationService escuelas;

    public LocationController(LocationService escuelas) {
        this.escuelas = escuelas;
    }

    @GetMapping
    public List<LocationSummary> list() {
        return escuelas.activeLocations();
    }

    @GetMapping("/{id}/turns")
    public List<UpcomingTurn> turns(@PathVariable UUID id) {
        return escuelas.upcomingTurns(id);
    }
}
