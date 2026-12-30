package ec.amaicoin.economy.compliance.application;

import ec.amaicoin.db.api.economy.EconomyDb;
import ec.amaicoin.db.error.DbRetry;
import ec.amaicoin.domain.repository.economy.LegalDocumentRepository;
import ec.amaicoin.files.Sha256;
import ec.amaicoin.web.error.ApiException;
import ec.amaicoin.web.support.PageResponse;
import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Los textos legales (RF-LEG-01.1). El archivo no se guarda: se publica en su dirección y aquí queda su huella, para probar
 * qué aceptó cada estudiante. Una versión no se corrige; se publica la siguiente y todos deben aceptarla otra vez.
 */
@Service
@DbRetry
@Transactional
public class DocumentService {

    private final EconomyDb db;
    private final LegalDocumentRepository documentos;

    public DocumentService(EconomyDb db, LegalDocumentRepository documentos) {
        this.db = db;
        this.documentos = documentos;
    }

    /** La versión vigente de cada documento. */
    @Transactional(readOnly = true)
    public List<PublishedDocument> current() {
        return documentos.findCurrent().stream().map(PublishedDocument::of).toList();
    }

    /** Todas las versiones, de la última publicada a la primera. */
    @Transactional(readOnly = true)
    public PageResponse<PublishedDocument> history(Pageable pagina) {
        return PageResponse.of(documentos.findAllByOrderByPublishedAtDesc(pagina), PublishedDocument::of);
    }

    /** @param archivo el mismo archivo que se ve en {@code url} */
    public int publish(String code, String titulo, String url, byte[] archivo) {
        if (archivo.length == 0) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "EMPTY_FILE", "Adjunta el archivo que vas a publicar");
        }
        return db.publishLegalDocument(code, titulo, url, Sha256.of(archivo));
    }
}
