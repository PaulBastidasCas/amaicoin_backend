package ec.amaicoin.domain.entity.economy;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.hibernate.annotations.Immutable;

/**
 * Aceptación de cada versión de los documentos publicados (evidencia del consentimiento). Inmutable. API
 * {@code fn_accept_legal_document} (nadie acepta por otro).
 */
@Entity
@Immutable
@Table(name = "user_consents")
public class UserConsent {

    @Id
    @Column(name = "id")
    private UUID id;

    @Column(name = "user_id")
    private UUID userId;

    @Column(name = "document_id")
    private UUID documentId;

    @Column(name = "accepted_at")
    private OffsetDateTime acceptedAt;

    /** Lo usa Hibernate. */
    protected UserConsent() {
    }

    public UUID getId() {
        return id;
    }

    public UUID getUserId() {
        return userId;
    }

    public UUID getDocumentId() {
        return documentId;
    }

    public OffsetDateTime getAcceptedAt() {
        return acceptedAt;
    }
}
