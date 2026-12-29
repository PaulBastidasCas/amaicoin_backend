package ec.amaicoin.commerce.shift.application;

import ec.amaicoin.commerce.shift.infrastructure.UpcomingTurn;
import ec.amaicoin.commerce.shift.infrastructure.UpcomingTurnReader;
import ec.amaicoin.db.error.DbRetry;
import ec.amaicoin.domain.entity.commerce.Location;
import ec.amaicoin.domain.repository.commerce.LocationRepository;
import ec.amaicoin.web.error.ApiException;
import ec.amaicoin.web.support.EditedVersion;
import ec.amaicoin.web.support.PageResponse;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Las escuelas: lo que cualquiera ve antes de pedir y lo que edita el administrador. */
@Service
@DbRetry
@Transactional
public class LocationService {

    public record LocationSummary(UUID id, String name, String address) {
    }

    /**
     * Una escuela como la edita el administrador. Al desactivarla, la base anula lo que ya no se podrá entregar.
     *
     * @param version la que tenía al abrirla; si otro la cambió mientras tanto, responde 409
     */
    public record LocationData(@NotBlank @Size(max = 120) String name, @Size(max = 255) String address,
            @NotNull Boolean active, Long version) {
    }

    public record LocationDetail(UUID id, String name, String address, boolean active, long version) {

        static LocationDetail of(Location escuela) {
            return new LocationDetail(escuela.getId(), escuela.getName(), escuela.getAddress(), escuela.isActive(),
                    escuela.getVersion());
        }
    }

    private final LocationRepository escuelas;
    private final UpcomingTurnReader turnos;

    public LocationService(LocationRepository escuelas, UpcomingTurnReader turnos) {
        this.escuelas = escuelas;
        this.turnos = turnos;
    }

    @Transactional(readOnly = true)
    public List<LocationSummary> activeLocations() {
        return escuelas.findActive().stream()
                .map(escuela -> new LocationSummary(escuela.getId(), escuela.getName(), escuela.getAddress())).toList();
    }

    @Transactional(readOnly = true)
    public List<UpcomingTurn> upcomingTurns(UUID locationId) {
        return turnos.findByLocation(locationId);
    }

    /** También las inactivas. */
    @Transactional(readOnly = true)
    public PageResponse<LocationDetail> list(Pageable pagina) {
        return PageResponse.of(escuelas.findAllByOrderByName(pagina), LocationDetail::of);
    }

    public LocationDetail create(LocationData datos) {
        return guardar(new Location(datos.name()), datos);
    }

    public LocationDetail update(UUID id, LocationData datos) {
        Location escuela = escuelas.findById(id).orElseThrow(() ->
                new ApiException(HttpStatus.NOT_FOUND, "LOCATION_NOT_FOUND", "Esa escuela no existe"));
        EditedVersion.check(datos.version(), escuela.getVersion(), "esta escuela");
        return guardar(escuela, datos);
    }

    private LocationDetail guardar(Location escuela, LocationData datos) {
        escuela.setName(datos.name().strip());
        escuela.setAddress(datos.address());
        escuela.setActive(datos.active());
        return LocationDetail.of(escuelas.save(escuela));
    }
}
