package ec.amaicoin.economy.compliance.application;

import ec.amaicoin.db.api.economy.EconomyDb;
import ec.amaicoin.db.error.DbRetry;
import ec.amaicoin.domain.entity.economy.UserConsent;
import ec.amaicoin.domain.repository.economy.LegalDocumentRepository;
import ec.amaicoin.domain.repository.economy.UserConsentRepository;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Lo que el estudiante acepta (RF-LEG-01): la casilla del registro antes de pedir, y el reglamento antes de usar monedas. */
@Service
@DbRetry
@Transactional
public class ConsentService {

    private final EconomyDb db;
    private final LegalDocumentRepository documentos;
    private final UserConsentRepository aceptaciones;

    public ConsentService(EconomyDb db, LegalDocumentRepository documentos, UserConsentRepository aceptaciones) {
        this.db = db;
        this.documentos = documentos;
        this.aceptaciones = aceptaciones;
    }

    @Transactional(readOnly = true)
    public List<ConsentStatus> list(UUID userId) {
        Map<UUID, OffsetDateTime> aceptados = aceptaciones.findByUserId(userId).stream()
                .collect(Collectors.toMap(UserConsent::getDocumentId, UserConsent::getAcceptedAt));
        return documentos.findCurrent().stream()
                .map(documento -> new ConsentStatus(documento.getCode(), documento.getVersion(), documento.getTitle(),
                        documento.getUrl(), aceptados.get(documento.getId())))
                .toList();
    }

    /** Acepta la versión vigente. Repetirlo no cambia nada. */
    public void accept(UUID userId, String code) {
        db.acceptLegalDocument(userId, code);
    }
}
