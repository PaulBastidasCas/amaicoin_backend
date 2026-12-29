package ec.amaicoin.commerce.shift.application;

import ec.amaicoin.db.error.DbRetry;
import ec.amaicoin.domain.entity.commerce.Schedule;
import ec.amaicoin.domain.repository.commerce.ScheduleRepository;
import ec.amaicoin.web.error.ApiException;
import ec.amaicoin.web.support.EditedVersion;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Las franjas de atención (RF-OPE-01). Al cambiar o desactivar una, la base revisa los pedidos abiertos: anula sin falta
 * los de efectivo que ya no se atenderán y nunca acorta el plazo de los pagados.
 */
@Service
@DbRetry
@Transactional
public class ScheduleService {

    /**
     * @param dayOfWeek de 1 (lunes) a 7 (domingo)
     * @param version la que tenía al abrirla; si otro la cambió mientras tanto, responde 409
     */
    public record ScheduleData(@NotNull UUID cartId, @NotNull UUID locationId, @NotBlank @Size(max = 60) String slotName,
            @NotNull @Min(1) @Max(7) Integer dayOfWeek, @NotNull LocalTime startTime, @NotNull LocalTime endTime,
            @NotNull Boolean active, Long version) {
    }

    public record ScheduleDetail(UUID id, UUID cartId, UUID locationId, String slotName, int dayOfWeek,
            LocalTime startTime, LocalTime endTime, boolean active, long version) {

        static ScheduleDetail of(Schedule s) {
            return new ScheduleDetail(s.getId(), s.getCartId(), s.getLocationId(), s.getSlotName(), s.getDayOfWeek(),
                    s.getStartTime(), s.getEndTime(), s.isActive(), s.getVersion());
        }
    }

    private final ScheduleRepository franjas;

    public ScheduleService(ScheduleRepository franjas) {
        this.franjas = franjas;
    }

    @Transactional(readOnly = true)
    public List<ScheduleDetail> list(UUID locationId) {
        return franjas.findByLocationIdOrderByDayOfWeekAscStartTimeAsc(locationId).stream().map(ScheduleDetail::of)
                .toList();
    }

    public ScheduleDetail create(ScheduleData datos) {
        validar(datos);
        return guardar(new Schedule(datos.cartId(), datos.locationId(), datos.slotName(), datos.dayOfWeek(),
                datos.startTime(), datos.endTime()), datos);
    }

    public ScheduleDetail update(UUID id, ScheduleData datos) {
        validar(datos);
        Schedule franja = franjas.findById(id).orElseThrow(() ->
                new ApiException(HttpStatus.NOT_FOUND, "SCHEDULE_NOT_FOUND", "Esa franja no existe"));
        EditedVersion.check(datos.version(), franja.getVersion(), "esta franja");
        if (!franja.getCartId().equals(datos.cartId()) || !franja.getLocationId().equals(datos.locationId())) {
            throw new ApiException(HttpStatus.CONFLICT, "SCHEDULE_PLACE_IMMUTABLE",
                    "El carrito y la escuela de una franja no se cambian: desactívala y crea otra");
        }
        return guardar(franja, datos);
    }

    private static void validar(ScheduleData datos) {
        if (!datos.endTime().isAfter(datos.startTime())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_TIMES", "La franja debe terminar después de empezar");
        }
    }

    private ScheduleDetail guardar(Schedule franja, ScheduleData datos) {
        franja.setSlotName(datos.slotName().strip());
        franja.setDayOfWeek(datos.dayOfWeek());
        franja.setStartTime(datos.startTime());
        franja.setEndTime(datos.endTime());
        franja.setActive(datos.active());
        return ScheduleDetail.of(franjas.save(franja));
    }
}
