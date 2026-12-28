package ec.amaicoin.web.error;

import java.util.List;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * Los errores que no vienen de la base, con la misma forma: un {@link ProblemDetail} con el campo {@code code}. Los de
 * Spring MVC (ruta inexistente, JSON mal escrito) usan el nombre de su estado HTTP.
 */
@RestControllerAdvice
public class ApiExceptionHandler extends ResponseEntityExceptionHandler {

    public record FieldProblem(String field, String message) {
    }

    @ExceptionHandler
    public ResponseEntity<ProblemDetail> handle(ApiException error) {
        return ResponseEntity.status(error.getStatus())
                .body(problema(error.getStatus(), error.getCode(), error.getMessage()));
    }

    @ExceptionHandler
    public ResponseEntity<ProblemDetail> handle(AuthenticationException error) {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).header(HttpHeaders.WWW_AUTHENTICATE, "Bearer")
                .body(problema(HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED", "Ingresa para continuar"));
    }

    @ExceptionHandler
    public ResponseEntity<ProblemDetail> handle(AccessDeniedException error) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .body(problema(HttpStatus.FORBIDDEN, "FORBIDDEN", "No tienes permiso para hacer esto"));
    }

    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(MethodArgumentNotValidException error,
            HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        ProblemDetail cuerpo = problema(status, "INVALID_REQUEST", "Revisa los datos que enviaste");
        List<FieldProblem> campos = error.getBindingResult().getFieldErrors().stream()
                .map(campo -> new FieldProblem(campo.getField(), campo.getDefaultMessage())).toList();
        cuerpo.setProperty("errors", campos);
        return handleExceptionInternal(error, cuerpo, headers, status, request);
    }

    @Override
    protected ResponseEntity<Object> handleMaxUploadSizeExceededException(MaxUploadSizeExceededException error,
            HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        return handleExceptionInternal(error, problema(status, "FILE_TOO_LARGE", "El archivo pesa demasiado: el límite es 5 MB"),
                headers, status, request);
    }

    @Override
    protected ResponseEntity<Object> createResponseEntity(Object body, HttpHeaders headers, HttpStatusCode status,
            WebRequest request) {
        if (body instanceof ProblemDetail cuerpo
                && (cuerpo.getProperties() == null || !cuerpo.getProperties().containsKey("code"))) {
            HttpStatus conocido = HttpStatus.resolve(status.value());
            cuerpo.setProperty("code", conocido != null ? conocido.name() : "ERROR");
        }
        return super.createResponseEntity(body, headers, status, request);
    }

    private static ProblemDetail problema(HttpStatusCode estado, String codigo, String mensaje) {
        ProblemDetail cuerpo = ProblemDetail.forStatusAndDetail(estado, mensaje);
        cuerpo.setProperty("code", codigo);
        return cuerpo;
    }
}
