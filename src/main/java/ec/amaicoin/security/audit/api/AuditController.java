package ec.amaicoin.security.audit.api;

import ec.amaicoin.domain.enums.AuditCategory;
import ec.amaicoin.security.audit.application.AuditService;
import ec.amaicoin.security.audit.application.SecurityAccount;
import ec.amaicoin.security.audit.infrastructure.AuditEntry;
import ec.amaicoin.security.audit.infrastructure.AuditFilter;
import ec.amaicoin.web.support.PageResponse;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin")
public class AuditController {

    private final AuditService bitacora;

    public AuditController(AuditService bitacora) {
        this.bitacora = bitacora;
    }

    /** @param subject la cuenta afectada */
    @GetMapping("/audit")
    public PageResponse<AuditEntry> find(@RequestParam(required = false) LocalDate from,
            @RequestParam(required = false) LocalDate to, @RequestParam(required = false) AuditCategory category,
            @RequestParam(required = false) String table, @RequestParam(required = false) UUID actor,
            @RequestParam(required = false) UUID subject, @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size) {
        return bitacora.find(new AuditFilter(from, to, category, table, actor, subject),
                PageResponse.request(page, size));
    }

    /** Las cuentas bloqueadas, con fallos recientes o con eventos de seguridad. */
    @GetMapping("/security")
    public PageResponse<SecurityAccount> accountsAtRisk(@RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size) {
        return bitacora.accountsAtRisk(PageResponse.request(page, size));
    }
}
