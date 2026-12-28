package ec.amaicoin.commerce.catalog.api;

import ec.amaicoin.commerce.catalog.application.CatalogService;
import ec.amaicoin.db.api.ActiveCatalogRow;
import ec.amaicoin.db.api.DigitalCatalogRow;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class CatalogController {

    private final CatalogService catalogo;

    public CatalogController(CatalogService catalogo) {
        this.catalogo = catalogo;
    }

    /** La ruta del estudiante incluye además lo que es solo para quien tiene el Pase. */
    @GetMapping({"/api/public/catalog", "/api/student/catalog"})
    public List<ActiveCatalogRow> physical(@RequestParam UUID locationId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime at) {
        return catalogo.physical(locationId, at);
    }

    @GetMapping("/api/student/digital-catalog")
    public List<DigitalCatalogRow> digital() {
        return catalogo.digital();
    }
}
