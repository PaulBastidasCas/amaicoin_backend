package ec.amaicoin.web.error;

import java.util.List;
import org.springframework.beans.TypeMismatchException;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;
import tools.jackson.core.JacksonException;

/**
 * Los errores que no vienen de la base, con la misma forma: un {@link ProblemDetail} con el campo {@code code}. Los de
 * Spring MVC vienen en inglés: aquí se cambia su mensaje (RNF-USA-04), y si se sabe qué dato está mal, va en
 * {@code errors}. Los demás, como una ruta inexistente, usan de código el nombre de su estado HTTP.
 */
@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
public class ApiExceptionHandler extends ResponseEntityExceptionHandler {

    private static final String FALTA = "es obligatorio";
    private static final String NO_VALE = "no tiene un valor válido";

    public record FieldProblem(String field, String message) {
    }

    @ExceptionHandler
    public ResponseEntity<ProblemDetail> handle(ApiException error) {
        ResponseEntity.BodyBuilder respuesta = ResponseEntity.status(error.getStatus());
        if (error.getRetryAfter() != null) {
            respuesta.header(HttpHeaders.RETRY_AFTER, String.valueOf(error.getRetryAfter().toSeconds() + 1));
        }
        return respuesta.body(problema(error.getStatus(), error.getCode(), error.getMessage()));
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

    /** Un formulario con archivos que llegó cortado o mal armado. */
    @ExceptionHandler
    public ResponseEntity<ProblemDetail> handle(MultipartException error) {
        return ResponseEntity.badRequest()
                .body(problema(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", "No pudimos leer los datos: envíalos otra vez"));
    }

    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(MethodArgumentNotValidException error,
            HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        return datosInvalidos(error, error.getBindingResult().getFieldErrors().stream()
                .map(campo -> new FieldProblem(campo.getField(), campo.getDefaultMessage())).toList(),
                headers, status, request);
    }

    @Override
    protected ResponseEntity<Object> handleMissingServletRequestParameter(MissingServletRequestParameterException error,
            HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        return datosInvalidos(error, List.of(new FieldProblem(error.getParameterName(), FALTA)), headers, status, request);
    }

    @Override
    protected ResponseEntity<Object> handleMissingServletRequestPart(MissingServletRequestPartException error,
            HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        return datosInvalidos(error, List.of(new FieldProblem(error.getRequestPartName(), FALTA)), headers, status, request);
    }

    /** Un dato de la dirección con otro formato, como un identificador que no es un UUID. */
    @Override
    protected ResponseEntity<Object> handleTypeMismatch(TypeMismatchException error, HttpHeaders headers,
            HttpStatusCode status, WebRequest request) {
        String campo = error instanceof MethodArgumentTypeMismatchException deLaRuta ? deLaRuta.getName()
                : error.getPropertyName();
        return datosInvalidos(error, campo == null ? List.of() : List.of(new FieldProblem(campo, NO_VALE)),
                headers, status, request);
    }

    /** Un JSON mal escrito, demasiado largo o con un valor que no corresponde a su campo. */
    @Override
    protected ResponseEntity<Object> handleHttpMessageNotReadable(HttpMessageNotReadableException error,
            HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        String campo = error.getCause() instanceof JacksonException json ? ruta(json) : "";
        return datosInvalidos(error, campo.isEmpty() ? List.of() : List.of(new FieldProblem(campo, NO_VALE)),
                headers, status, request);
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
            cuerpo.setDetail(mensaje(status));
        }
        return super.createResponseEntity(body, headers, status, request);
    }

    private ResponseEntity<Object> datosInvalidos(Exception error, List<FieldProblem> campos, HttpHeaders headers,
            HttpStatusCode status, WebRequest request) {
        ProblemDetail cuerpo = problema(status, "INVALID_REQUEST", "Revisa los datos que enviaste");
        cuerpo.setProperty("errors", campos);
        return handleExceptionInternal(error, cuerpo, headers, status, request);
    }

    /** Dónde está el valor que no se pudo leer, como {@code items[0].quantity}. */
    private static String ruta(JacksonException error) {
        StringBuilder ruta = new StringBuilder();
        for (JacksonException.Reference paso : error.getPath()) {
            if (paso.getPropertyName() == null) {
                ruta.append('[').append(paso.getIndex()).append(']');
            } else {
                ruta.append(ruta.isEmpty() ? "" : ".").append(paso.getPropertyName());
            }
        }
        return ruta.toString();
    }

    private static String mensaje(HttpStatusCode estado) {
        return switch (estado.value()) {
            case 404 -> "Esa dirección no existe";
            case 405 -> "Esa dirección no admite esta operación";
            case 406, 415 -> "La API no usa ese formato de datos";
            default -> estado.is4xxClientError() ? "No pudimos entender la petición" : "No pudimos atender la petición";
        };
    }

    private static ProblemDetail problema(HttpStatusCode estado, String codigo, String mensaje) {
        ProblemDetail cuerpo = ProblemDetail.forStatusAndDetail(estado, mensaje);
        cuerpo.setProperty("code", codigo);
        return cuerpo;
    }
}
