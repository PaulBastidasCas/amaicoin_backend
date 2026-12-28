package ec.amaicoin.commerce.shift.application;

import ec.amaicoin.commerce.shift.infrastructure.StaffMember;
import ec.amaicoin.commerce.shift.infrastructure.StaffReader;
import ec.amaicoin.db.error.DbRetry;
import ec.amaicoin.domain.entity.commerce.Cart;
import ec.amaicoin.domain.entity.commerce.CartStaff;
import ec.amaicoin.domain.repository.commerce.CartRepository;
import ec.amaicoin.domain.repository.commerce.CartStaffRepository;
import ec.amaicoin.web.error.ApiException;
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

/** Los carritos y sus vendedores (RF-OPE-01). */
@Service
@DbRetry
@Transactional
public class CartService {

    /** Al desactivar un carrito, la base anula lo que ya no podrá entregar. */
    public record CartData(@NotBlank @Size(max = 100) String name, @NotNull Boolean active) {
    }

    public record CartDetail(UUID id, String name, boolean active) {

        static CartDetail of(Cart carrito) {
            return new CartDetail(carrito.getId(), carrito.getName(), carrito.isActive());
        }
    }

    private final CartRepository carritos;
    private final CartStaffRepository asignaciones;
    private final StaffReader vendedores;

    public CartService(CartRepository carritos, CartStaffRepository asignaciones, StaffReader vendedores) {
        this.carritos = carritos;
        this.asignaciones = asignaciones;
        this.vendedores = vendedores;
    }

    @Transactional(readOnly = true)
    public PageResponse<CartDetail> list(Pageable pagina) {
        return PageResponse.of(carritos.findAllByOrderByName(pagina), CartDetail::of);
    }

    public CartDetail create(CartData datos) {
        return guardar(new Cart(datos.name()), datos);
    }

    public CartDetail update(UUID id, CartData datos) {
        return guardar(carritos.findById(id).orElseThrow(() ->
                new ApiException(HttpStatus.NOT_FOUND, "CART_NOT_FOUND", "Ese carrito no existe")), datos);
    }

    @Transactional(readOnly = true)
    public List<StaffMember> staff(UUID cartId) {
        return vendedores.findByCart(cartId);
    }

    /** Repetirlo no cambia nada. La base solo acepta vendedores activos. */
    public void assign(UUID cartId, UUID userId) {
        if (asignaciones.findByCartIdAndUserId(cartId, userId).isEmpty()) {
            asignaciones.save(new CartStaff(cartId, userId));
        }
    }

    public void unassign(UUID cartId, UUID userId) {
        asignaciones.findByCartIdAndUserId(cartId, userId).ifPresent(asignaciones::delete);
    }

    private CartDetail guardar(Cart carrito, CartData datos) {
        carrito.setName(datos.name().strip());
        carrito.setActive(datos.active());
        return CartDetail.of(carritos.save(carrito));
    }
}
