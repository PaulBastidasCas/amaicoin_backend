package ec.amaicoin.economy.compliance.application;

import ec.amaicoin.domain.entity.economy.LegalDocument;
import java.time.OffsetDateTime;

/** Una versión publicada. Con {@code sha256} cualquiera comprueba que el archivo no cambió. */
public record PublishedDocument(String code, int version, String title, String url, String sha256,
        OffsetDateTime publishedAt) {

    static PublishedDocument of(LegalDocument d) {
        return new PublishedDocument(d.getCode(), d.getVersion(), d.getTitle(), d.getUrl(), d.getContentSha256(),
                d.getPublishedAt());
    }
}
