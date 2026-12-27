package ec.amaicoin.domain.entity.economy;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.hibernate.annotations.Immutable;

/**
 * Versiones publicadas de la declaración de edad, del reglamento de monedas y de la política de privacidad, con el
 * SHA-256 de su texto. Inmutable. API {@code fn_publish_legal_document}.
 */
@Entity
@Immutable
@Table(name = "legal_documents")
public class LegalDocument {

    @Id
    @Column(name = "id")
    private UUID id;

    @Column(name = "code")
    private String code;

    @Column(name = "version")
    private int version;

    @Column(name = "title")
    private String title;

    @Column(name = "url")
    private String url;

    @Column(name = "content_sha256")
    private String contentSha256;

    @Column(name = "published_at")
    private OffsetDateTime publishedAt;

    @Column(name = "created_by")
    private UUID createdBy;

    /** Lo usa Hibernate. */
    protected LegalDocument() {
    }

    public UUID getId() {
        return id;
    }

    public String getCode() {
        return code;
    }

    public int getVersion() {
        return version;
    }

    public String getTitle() {
        return title;
    }

    public String getUrl() {
        return url;
    }

    public String getContentSha256() {
        return contentSha256;
    }

    public OffsetDateTime getPublishedAt() {
        return publishedAt;
    }

    public UUID getCreatedBy() {
        return createdBy;
    }
}
