package ec.amaicoin.domain.repository.economy;

import ec.amaicoin.domain.entity.economy.LegalDocument;
import ec.amaicoin.domain.repository.ReadOnlyRepository;
import java.util.UUID;

public interface LegalDocumentRepository extends ReadOnlyRepository<LegalDocument, UUID> {
}
