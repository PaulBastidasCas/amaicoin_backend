package ec.amaicoin.commerce.shift.api;

import ec.amaicoin.commerce.shift.application.CartService;
import ec.amaicoin.commerce.shift.application.CartService.CartData;
import ec.amaicoin.commerce.shift.application.CartService.CartDetail;
import ec.amaicoin.commerce.shift.infrastructure.StaffMember;
import ec.amaicoin.web.support.PageResponse;
import jakarta.validation.Valid;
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

/** Los carritos y sus vendedores. */
@RestController
@RequestMapping("/api/admin/carts")
public class CartAdminController {

    private final CartService carritos;

    public CartAdminController(CartService carritos) {
        this.carritos = carritos;
    }

    @GetMapping
    public PageResponse<CartDetail> list(@RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size) {
        return carritos.list(PageResponse.request(page, size));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public CartDetail create(@Valid @RequestBody CartData datos) {
        return carritos.create(datos);
    }

    @PutMapping("/{id}")
    public CartDetail update(@PathVariable UUID id, @Valid @RequestBody CartData datos) {
        return carritos.update(id, datos);
    }

    @GetMapping("/{id}/staff")
    public List<StaffMember> staff(@PathVariable UUID id) {
        return carritos.staff(id);
    }

    @PutMapping("/{id}/staff/{userId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void assign(@PathVariable UUID id, @PathVariable UUID userId) {
        carritos.assign(id, userId);
    }

    @DeleteMapping("/{id}/staff/{userId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void unassign(@PathVariable UUID id, @PathVariable UUID userId) {
        carritos.unassign(id, userId);
    }
}
