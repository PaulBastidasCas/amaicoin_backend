package ec.amaicoin.security.audit.application;

import ec.amaicoin.db.error.DbRetry;
import ec.amaicoin.domain.repository.security.AdminSecurityOverviewRepository;
import ec.amaicoin.security.audit.infrastructure.AuditEntry;
import ec.amaicoin.security.audit.infrastructure.AuditFilter;
import ec.amaicoin.security.audit.infrastructure.AuditReader;
import ec.amaicoin.web.support.PageResponse;
import java.util.function.Function;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Quién cambió qué y qué cuentas están en riesgo (RF-AUT-02.10 y RF-AUT-02.11). La bitácora solo se lee. */
@Service
@DbRetry
@Transactional(readOnly = true)
public class AuditService {

    private final AuditReader bitacora;
    private final AdminSecurityOverviewRepository panel;

    public AuditService(AuditReader bitacora, AdminSecurityOverviewRepository panel) {
        this.bitacora = bitacora;
        this.panel = panel;
    }

    public PageResponse<AuditEntry> find(AuditFilter filtro, Pageable pagina) {
        return PageResponse.of(bitacora.find(filtro, pagina), Function.identity());
    }

    public PageResponse<SecurityAccount> accountsAtRisk(Pageable pagina) {
        return PageResponse.of(
                panel.findAllByOrderByPasswordLockedDescPinLockedDescFailures24hDescUserIdAsc(pagina),
                SecurityAccount::of);
    }
}
