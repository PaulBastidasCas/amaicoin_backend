package ec.amaicoin.commerce.catalog.application;

import ec.amaicoin.db.error.DbRetry;
import ec.amaicoin.domain.entity.commerce.Product;
import ec.amaicoin.domain.enums.ProductType;
import ec.amaicoin.domain.repository.commerce.ProductRepository;
import ec.amaicoin.files.FileStorage;
import ec.amaicoin.files.ImageFile;
import ec.amaicoin.web.error.ApiException;
import ec.amaicoin.web.support.PageResponse;
import java.util.Objects;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** El catálogo del administrador (RF-OPE-02). Un producto no se borra: se desactiva. */
@Service
@DbRetry
@Transactional
public class ProductService {

    private final ProductRepository productos;
    private final FileStorage archivos;

    public ProductService(ProductRepository productos, FileStorage archivos) {
        this.productos = productos;
        this.archivos = archivos;
    }

    /** Guarda una imagen pública y devuelve la dirección que va en el producto. No toca la base. */
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public String uploadImage(ImageFile imagen) {
        return archivos.saveProductImage(imagen);
    }

    /** @param tipo solo los de ese tipo; sin él, todos */
    @Transactional(readOnly = true)
    public PageResponse<ProductSummary> list(ProductType tipo, Pageable pagina) {
        return PageResponse.of(tipo == null ? productos.findAllByOrderByName(pagina)
                : productos.findByTypeOrderByName(tipo, pagina), ProductSummary::of);
    }

    @Transactional(readOnly = true)
    public ProductSummary get(UUID id) {
        return ProductSummary.of(buscar(id));
    }

    public ProductSummary create(ProductData datos) {
        Product nuevo = new Product(datos.name(), datos.price(), datos.type());
        copiar(datos, nuevo);
        return ProductSummary.of(productos.save(nuevo));
    }

    public ProductSummary update(UUID id, ProductData datos) {
        Product producto = buscar(id);
        if (!Objects.equals(datos.version(), producto.getVersion())) {
            throw new ApiException(HttpStatus.CONFLICT, "VERSION_CONFLICT",
                    "Alguien cambió este producto mientras lo editabas: vuelve a cargarlo");
        }
        if (datos.type() != producto.getType()) {
            throw new ApiException(HttpStatus.CONFLICT, "PRODUCT_TYPE_IMMUTABLE",
                    "El tipo de un producto no se cambia: crea otro producto");
        }
        copiar(datos, producto);
        return ProductSummary.of(productos.save(producto));
    }

    private Product buscar(UUID id) {
        return productos.findById(id).orElseThrow(() ->
                new ApiException(HttpStatus.NOT_FOUND, "PRODUCT_NOT_FOUND", "Ese producto no existe"));
    }

    private static void copiar(ProductData datos, Product producto) {
        producto.setName(datos.name().strip());
        producto.setDescription(datos.description());
        producto.setImageUrl(datos.imageUrl());
        producto.setPrice(datos.price());
        producto.setCoinPrice(datos.coinPrice());
        producto.setUnitCost(datos.unitCost());
        producto.setPointsReward(datos.pointsReward());
        producto.setDigitalAmount(datos.digitalAmount());
        producto.setGameCode(datos.gameCode());
        producto.setAvatarSlot(datos.avatarSlot());
        producto.setAvatarAssetKey(datos.avatarAssetKey());
        producto.setRarity(datos.rarity());
        producto.setMaxSupply(datos.maxSupply());
        producto.setExclusive(Boolean.TRUE.equals(datos.exclusive()));
        producto.setSpecial(Boolean.TRUE.equals(datos.special()));
        producto.setRequiresPromotion(Boolean.TRUE.equals(datos.requiresPromotion()));
        producto.setMembersOnly(Boolean.TRUE.equals(datos.membersOnly()));
        producto.setPassOnly(Boolean.TRUE.equals(datos.passOnly()));
        producto.setActive(!Boolean.FALSE.equals(datos.active()));
    }
}
