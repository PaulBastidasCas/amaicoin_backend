package ec.amaicoin.commerce.shift.api;

import ec.amaicoin.commerce.shift.application.LocationService;
import ec.amaicoin.commerce.shift.application.LocationService.LocationSummary;
import ec.amaicoin.commerce.shift.infrastructure.UpcomingTurn;
import ec.amaicoin.web.support.PublicCache;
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
    private final PublicCache recordado;

    public LocationController(LocationService escuelas, PublicCache recordado) {
        this.escuelas = escuelas;
        this.recordado = recordado;
    }

    @GetMapping
    public List<LocationSummary> list() {
        return recordado.get("locations", escuelas::activeLocations);
    }

    @GetMapping("/{id}/turns")
    public List<UpcomingTurn> turns(@PathVariable UUID id) {
        return recordado.get(List.of("turns", id), () -> escuelas.upcomingTurns(id));
    }
}
