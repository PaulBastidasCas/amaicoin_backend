package ec.amaicoin.economy.compliance.api;

import ec.amaicoin.economy.compliance.application.DocumentService;
import ec.amaicoin.economy.compliance.application.PublishedDocument;
import ec.amaicoin.web.support.PageResponse;
import ec.amaicoin.web.support.PublicCache;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.io.IOException;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** Los textos legales: cualquiera lee los vigentes, y el administrador publica versiones nuevas. */
@RestController
public class DocumentController {

    /** La base reconoce estos tres códigos: otro no serviría para nada. */
    public record NewDocument(
            @NotNull @Pattern(regexp = "REGLAMENTO_MONEDAS|PRIVACIDAD|DECLARACION_EDAD",
                    message = "debe ser REGLAMENTO_MONEDAS, PRIVACIDAD o DECLARACION_EDAD") String code,
            @NotBlank @Size(max = 150) String title,
            @NotNull @Size(max = 500) @Pattern(regexp = "https://\\S+", message = "debe ser una dirección https") String url) {
    }

    public record NewVersion(String code, int version) {
    }

    private final DocumentService documentos;
    private final PublicCache recordado;

    public DocumentController(DocumentService documentos, PublicCache recordado) {
        this.documentos = documentos;
        this.recordado = recordado;
    }

    /** Sin sesión, porque se leen antes de registrarse. */
    @GetMapping("/api/public/documents")
    public List<PublishedDocument> current() {
        return recordado.get("documents", documentos::current);
    }

    @GetMapping("/api/admin/documents")
    public PageResponse<PublishedDocument> history(@RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return documentos.history(PageResponse.request(page, size));
    }

    /** La parte «document» lleva los datos en JSON, y «file», el archivo publicado. */
    @PostMapping(path = "/api/admin/documents", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public NewVersion publish(@Valid @RequestPart("document") NewDocument datos,
            @RequestPart("file") MultipartFile archivo) throws IOException {
        return new NewVersion(datos.code(),
                documentos.publish(datos.code(), datos.title(), datos.url(), archivo.getBytes()));
    }
}
