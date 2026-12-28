package ec.amaicoin.gamification.code.api;

import ec.amaicoin.gamification.code.application.CodeBatch;
import ec.amaicoin.gamification.code.application.CodeDetail;
import ec.amaicoin.gamification.code.application.CodeService;
import ec.amaicoin.web.support.PageResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/codes")
public class CodeAdminController {

    public record NewCodes(List<String> codes) {
    }

    /** Sin {@code expiresAt}, el código no vence. */
    public record CodeChange(@NotNull Boolean active, OffsetDateTime expiresAt) {
    }

    private final CodeService codigos;

    public CodeAdminController(CodeService codigos) {
        this.codigos = codigos;
    }

    @GetMapping
    public PageResponse<CodeDetail> list(@RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size) {
        return codigos.list(PageResponse.request(page, size));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public NewCodes generate(@Valid @RequestBody CodeBatch datos) {
        return new NewCodes(codigos.generate(datos));
    }

    @PutMapping("/{id}")
    public CodeDetail update(@PathVariable UUID id, @Valid @RequestBody CodeChange datos) {
        return codigos.update(id, datos.active(), datos.expiresAt());
    }
}
