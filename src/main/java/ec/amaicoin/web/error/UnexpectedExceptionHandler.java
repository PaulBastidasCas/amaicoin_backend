package ec.amaicoin.web.error;

import jakarta.servlet.http.HttpServletRequest;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.HandlerMapping;
import org.springframework.web.util.DisconnectedClientHelper;

/**
 * Los errores que nadie previó. Responde 500 con la misma forma que los demás y sin el mensaje interno; el
 * {@code errorId} también queda en los registros, para encontrarlo. Va de último: Spring usa el primer manejador que
 * acepte el error, aunque otro sea más específico.
 */
@RestControllerAdvice
@Order(Ordered.LOWEST_PRECEDENCE)
public class UnexpectedExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(UnexpectedExceptionHandler.class);
    private static final int LARGO_DEL_ID = 8;

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ProblemDetail> handle(Exception error, HttpServletRequest request) {
        if (DisconnectedClientHelper.isClientDisconnectedException(error)) {
            return null;                                // cerró la página: ya no hay a quién responder
        }
        String id = UUID.randomUUID().toString().substring(0, LARGO_DEL_ID);
        // El patrón de la ruta y no la dirección, que puede llevar el QR de un invitado.
        log.error("Error inesperado {} en {} {}", id, request.getMethod(),
                request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE), error);
        ProblemDetail cuerpo = ProblemDetail.forStatusAndDetail(HttpStatus.INTERNAL_SERVER_ERROR,
                "Ocurrió un error inesperado. Si se repite, avísanos con este número: " + id);
        cuerpo.setProperty("code", "INTERNAL_ERROR");
        cuerpo.setProperty("errorId", id);
        return ResponseEntity.internalServerError().body(cuerpo);
    }
}
