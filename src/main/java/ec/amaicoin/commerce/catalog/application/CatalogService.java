package ec.amaicoin.commerce.catalog.application;

import ec.amaicoin.db.api.commerce.ActiveCatalogRow;
import ec.amaicoin.db.api.commerce.CommerceDb;
import ec.amaicoin.db.api.commerce.DigitalCatalogRow;
import ec.amaicoin.db.error.DbRetry;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Lo que se puede comprar. Qué ve cada quien lo decide la base, con el usuario de la sesión. */
@Service
@DbRetry
@Transactional(readOnly = true)
public class CatalogService {

    private final CommerceDb db;

    public CatalogService(CommerceDb db) {
        this.db = db;
    }

    /** @param at instante del turno; sin él, el turno que atiende ahora */
    public List<ActiveCatalogRow> physical(UUID locationId, OffsetDateTime at) {
        return db.activeCatalog(locationId, at);
    }

    public List<DigitalCatalogRow> digital() {
        return db.digitalCatalog();
    }
}
