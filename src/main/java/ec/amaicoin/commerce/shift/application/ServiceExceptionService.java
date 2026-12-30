package ec.amaicoin.commerce.shift.application;

import ec.amaicoin.db.api.CommonDb;
import ec.amaicoin.db.error.DbRetry;
import ec.amaicoin.domain.entity.commerce.ServiceException;
import ec.amaicoin.domain.repository.commerce.ServiceExceptionRepository;
import ec.amaicoin.web.support.PageResponse;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Los días sin atención: feriados, días sin clases o un carrito que no llega. La base anula sin falta los pedidos en
 * efectivo de esos turnos y amplía el plazo de los pagados.
 */
@Service
@DbRetry
@Transactional
public class ServiceExceptionService {

    /** Una escuela, un turno o, sin ninguno de los dos, todas las escuelas. */
    public record DayOff(@NotNull LocalDate serviceDay, UUID locationId, UUID scheduleId,
            @NotBlank @Size(max = 120) String reason) {
    }

    public record DayOffDetail(UUID id, LocalDate serviceDay, UUID locationId, UUID scheduleId, String reason) {

        static DayOffDetail of(ServiceException e) {
            return new DayOffDetail(e.getId(), e.getServiceDay(), e.getLocationId(), e.getScheduleId(), e.getReason());
        }
    }

    private final CommonDb db;
    private final ServiceExceptionRepository dias;

    public ServiceExceptionService(CommonDb db, ServiceExceptionRepository dias) {
        this.db = db;
        this.dias = dias;
    }

    /** Desde hoy en adelante. */
    @Transactional(readOnly = true)
    public PageResponse<DayOffDetail> upcoming(Pageable pagina) {
        return PageResponse.of(dias.findByServiceDayGreaterThanEqualOrderByServiceDay(db.today(), pagina),
                DayOffDetail::of);
    }

    public DayOffDetail create(DayOff datos) {
        return DayOffDetail.of(dias.save(new ServiceException(datos.serviceDay(), datos.locationId(),
                datos.scheduleId(), datos.reason().strip())));
    }

    /** Ese día vuelve a recibir pedidos; los que se anularon no se recuperan. */
    public void delete(UUID id) {
        dias.findById(id).ifPresent(dias::delete);
    }
}
