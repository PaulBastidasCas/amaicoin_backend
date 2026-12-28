package ec.amaicoin.commerce.catalog.api;

import ec.amaicoin.commerce.catalog.application.ProductData;
import ec.amaicoin.commerce.catalog.application.ProductService;
import ec.amaicoin.commerce.catalog.application.ProductSummary;
import ec.amaicoin.domain.enums.ProductType;
import ec.amaicoin.files.ImageFile;
import ec.amaicoin.web.support.PageResponse;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/admin/products")
public class ProductAdminController {

    /** La dirección para poner en {@code imageUrl}. */
    public record UploadedImage(String url) {
    }

    private final ProductService productos;

    public ProductAdminController(ProductService productos) {
        this.productos = productos;
    }

    @GetMapping
    public PageResponse<ProductSummary> list(@RequestParam(required = false) ProductType type,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "50") int size) {
        return productos.list(type, PageResponse.request(page, size));
    }

    @GetMapping("/{id}")
    public ProductSummary get(@PathVariable UUID id) {
        return productos.get(id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ProductSummary create(@Valid @RequestBody ProductData datos) {
        return productos.create(datos);
    }

    @PostMapping(path = "/images", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public UploadedImage uploadImage(@RequestPart("image") MultipartFile imagen) {
        return new UploadedImage(productos.uploadImage(ImageFile.of(imagen)));
    }

    /** Reemplaza todos los datos, así que hay que enviar también los que no cambian y la {@code version} leída. */
    @PutMapping("/{id}")
    public ProductSummary update(@PathVariable UUID id, @Valid @RequestBody ProductData datos) {
        return productos.update(id, datos);
    }
}
