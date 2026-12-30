package ec.amaicoin.commerce.shift.api;

import ec.amaicoin.commerce.shift.application.LocationService;
import ec.amaicoin.commerce.shift.application.LocationService.LocationData;
import ec.amaicoin.commerce.shift.application.LocationService.LocationDetail;
import ec.amaicoin.commerce.shift.application.PickupService;
import ec.amaicoin.commerce.shift.application.ScheduleService;
import ec.amaicoin.commerce.shift.application.ScheduleService.ScheduleData;
import ec.amaicoin.commerce.shift.application.ScheduleService.ScheduleDetail;
import ec.amaicoin.commerce.shift.application.ServiceExceptionService;
import ec.amaicoin.commerce.shift.application.ServiceExceptionService.DayOff;
import ec.amaicoin.commerce.shift.application.ServiceExceptionService.DayOffDetail;
import ec.amaicoin.commerce.shift.application.UnclaimedOrder;
import ec.amaicoin.db.api.commerce.OrderTicketRow;
import ec.amaicoin.web.support.PageResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Las escuelas, sus franjas, los días sin atención y los plazos de retiro. */
@RestController
@RequestMapping("/api/admin")
public class ShiftAdminController {

    public record PickupExtension(@NotNull LocalDate day, @NotBlank @Size(max = 200) String note) {
    }

    private final LocationService escuelas;
    private final ScheduleService franjas;
    private final ServiceExceptionService dias;
    private final PickupService retiros;

    public ShiftAdminController(LocationService escuelas, ScheduleService franjas, ServiceExceptionService dias,
            PickupService retiros) {
        this.escuelas = escuelas;
        this.franjas = franjas;
        this.dias = dias;
        this.retiros = retiros;
    }

    @GetMapping("/locations")
    public PageResponse<LocationDetail> locations(@RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size) {
        return escuelas.list(PageResponse.request(page, size));
    }

    @PostMapping("/locations")
    @ResponseStatus(HttpStatus.CREATED)
    public LocationDetail createLocation(@Valid @RequestBody LocationData datos) {
        return escuelas.create(datos);
    }

    @PutMapping("/locations/{id}")
    public LocationDetail updateLocation(@PathVariable UUID id, @Valid @RequestBody LocationData datos) {
        return escuelas.update(id, datos);
    }

    @GetMapping("/schedules")
    public List<ScheduleDetail> schedules(@RequestParam UUID locationId) {
        return franjas.list(locationId);
    }

    @PostMapping("/schedules")
    @ResponseStatus(HttpStatus.CREATED)
    public ScheduleDetail createSchedule(@Valid @RequestBody ScheduleData datos) {
        return franjas.create(datos);
    }

    @PutMapping("/schedules/{id}")
    public ScheduleDetail updateSchedule(@PathVariable UUID id, @Valid @RequestBody ScheduleData datos) {
        return franjas.update(id, datos);
    }

    @GetMapping("/days-off")
    public PageResponse<DayOffDetail> daysOff(@RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size) {
        return dias.upcoming(PageResponse.request(page, size));
    }

    @PostMapping("/days-off")
    @ResponseStatus(HttpStatus.CREATED)
    public DayOffDetail createDayOff(@Valid @RequestBody DayOff datos) {
        return dias.create(datos);
    }

    @DeleteMapping("/days-off/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteDayOff(@PathVariable UUID id) {
        dias.delete(id);
    }

    @GetMapping("/unclaimed-orders")
    public PageResponse<UnclaimedOrder> unclaimed(@RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size) {
        return retiros.unclaimed(PageResponse.request(page, size));
    }

    @PostMapping("/unclaimed-orders/{orderId}/extend")
    public OrderTicketRow extend(@PathVariable UUID orderId, @Valid @RequestBody PickupExtension datos) {
        return retiros.extend(orderId, datos.day(), datos.note());
    }
}
