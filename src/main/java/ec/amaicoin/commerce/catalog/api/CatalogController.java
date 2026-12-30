package ec.amaicoin.commerce.catalog.api;

import ec.amaicoin.commerce.catalog.application.CatalogService;
import ec.amaicoin.db.api.commerce.ActiveCatalogRow;
import ec.amaicoin.db.api.commerce.DigitalCatalogRow;
import ec.amaicoin.web.support.PublicCache;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class CatalogController {

    /** La ruta pública no mira la sesión: su respuesta solo depende de esto. */
    private record Consulta(String ruta, UUID locationId, OffsetDateTime at) {
    }

    private final CatalogService catalogo;
    private final PublicCache recordado;

    public CatalogController(CatalogService catalogo, PublicCache recordado) {
        this.catalogo = catalogo;
        this.recordado = recordado;
    }

    @GetMapping("/api/public/catalog")
    public List<ActiveCatalogRow> guest(@RequestParam UUID locationId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime at) {
        return recordado.get(new Consulta("catalog", locationId, at), () -> catalogo.physical(locationId, at));
    }

    /** De lo digital, solo los productos especiales: el invitado los ve, y para comprarlos crea una cuenta (AP022). */
    @GetMapping("/api/public/digital-catalog")
    public List<DigitalCatalogRow> guestDigital() {
        return recordado.get("digital-catalog", catalogo::digital);
    }

    /** Incluye además lo que es solo para quien tiene el Pase, y cuántas unidades puede llevar quien llama. */
    @GetMapping("/api/student/catalog")
    public List<ActiveCatalogRow> physical(@RequestParam UUID locationId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime at) {
        return catalogo.physical(locationId, at);
    }

    @GetMapping("/api/student/digital-catalog")
    public List<DigitalCatalogRow> digital() {
        return catalogo.digital();
    }
}
