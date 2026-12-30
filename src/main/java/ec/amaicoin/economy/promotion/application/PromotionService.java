package ec.amaicoin.economy.promotion.application;

import ec.amaicoin.db.api.economy.EconomyDb;
import ec.amaicoin.db.api.economy.PromotionRow;
import ec.amaicoin.db.error.DbRetry;
import ec.amaicoin.domain.entity.economy.Promotion;
import ec.amaicoin.domain.entity.economy.PromotionProduct;
import ec.amaicoin.domain.repository.economy.PromotionProductRepository;
import ec.amaicoin.domain.repository.economy.PromotionRepository;
import ec.amaicoin.economy.promotion.infrastructure.PromotionItem;
import ec.amaicoin.economy.promotion.infrastructure.PromotionItemReader;
import ec.amaicoin.web.error.ApiException;
import ec.amaicoin.web.support.EditedVersion;
import ec.amaicoin.web.support.PageResponse;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Las promociones en TiendaCoin (RF-MON-04). Ni una promoción ni sus productos se borran, porque hay pedidos que los usan:
 * se desactiva la promoción.
 */
@Service
@DbRetry
@Transactional
public class PromotionService {

    private final EconomyDb db;
    private final PromotionRepository promociones;
    private final PromotionProductRepository precios;
    private final PromotionItemReader productos;

    public PromotionService(EconomyDb db, PromotionRepository promociones, PromotionProductRepository precios,
            PromotionItemReader productos) {
        this.db = db;
        this.promociones = promociones;
        this.precios = precios;
        this.productos = productos;
    }

    /** Las vigentes para quien pregunta, con los cupos que le quedan. Primero la que termina antes. */
    @Transactional(readOnly = true)
    public List<PromotionOffer> current() {
        Map<UUID, List<PromotionRow>> porPromocion = db.promotions().stream()
                .collect(Collectors.groupingBy(PromotionRow::promotionId, LinkedHashMap::new, Collectors.toList()));
        return porPromocion.values().stream().map(PromotionOffer::of).toList();
    }

    /** Todas, de la más nueva a la más antigua. */
    @Transactional(readOnly = true)
    public PageResponse<PromotionSummary> list(Pageable pagina) {
        return PageResponse.of(promociones.findAllByOrderByStartsAtDesc(pagina), PromotionSummary::of);
    }

    @Transactional(readOnly = true)
    public List<PromotionItem> items(UUID promotionId) {
        return productos.findByPromotion(promotionId);
    }

    public PromotionSummary create(UUID adminId, PromotionData datos) {
        validar(datos);
        return guardar(new Promotion(datos.code(), datos.name(), datos.startsAt(), datos.endsAt(), adminId), datos);
    }

    public PromotionSummary update(UUID id, PromotionData datos) {
        validar(datos);
        Promotion promocion = buscar(id);
        EditedVersion.check(datos.version(), promocion.getVersion(), "esta promoción");
        return guardar(promocion, datos);
    }

    /** Agrega el producto o cambia su precio y sus cupos. Los pedidos ya hechos conservan el precio que tenían. */
    public void setProduct(UUID promotionId, UUID productId, PromotionPrice datos) {
        buscar(promotionId);
        PromotionProduct precio = precios.findByPromotionIdAndProductId(promotionId, productId)
                .orElseGet(() -> new PromotionProduct(promotionId, productId, datos.coinPrice()));
        precio.setCoinPrice(datos.coinPrice());
        precio.setMaxUnitsPerUser(datos.maxUnitsPerUser());
        precio.setMaxUnitsTotal(datos.maxUnitsTotal());
        precios.save(precio);
    }

    private Promotion buscar(UUID id) {
        return promociones.findById(id).orElseThrow(() ->
                new ApiException(HttpStatus.NOT_FOUND, "PROMOTION_NOT_FOUND", "Esa promoción no existe"));
    }

    private static void validar(PromotionData datos) {
        if (!datos.endsAt().isAfter(datos.startsAt())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_TIMES",
                    "La promoción debe terminar después de empezar");
        }
    }

    private PromotionSummary guardar(Promotion promocion, PromotionData datos) {
        promocion.setCode(datos.code());
        promocion.setName(datos.name().strip());
        promocion.setDescription(datos.description());
        promocion.setImageUrl(datos.imageUrl());
        promocion.setStartsAt(datos.startsAt());
        promocion.setEndsAt(datos.endsAt());
        promocion.setMembersOnly(datos.membersOnly());
        promocion.setActive(datos.active());
        return PromotionSummary.of(promociones.save(promocion));
    }
}
