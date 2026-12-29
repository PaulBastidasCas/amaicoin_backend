package ec.amaicoin.web.error;

import java.time.Duration;
import org.springframework.http.HttpStatus;

/** Un rechazo que decide Java, no la base: la PWA recibe el estado, el código y un mensaje para mostrar. */
public class ApiException extends RuntimeException {

    private final HttpStatus status;
    private final String code;
    private final Duration retryAfter;

    public ApiException(HttpStatus status, String code, String message) {
        this(status, code, message, null);
    }

    private ApiException(HttpStatus status, String code, String message, Duration retryAfter) {
        super(message);
        this.status = status;
        this.code = code;
        this.retryAfter = retryAfter;
    }

    /** Pasó un límite de frecuencia. {@code espera}: cuánto falta para poder seguir. */
    public static ApiException tooManyRequests(String message, Duration espera) {
        return new ApiException(HttpStatus.TOO_MANY_REQUESTS, "TOO_MANY_REQUESTS", message, espera);
    }

    /** El servidor está lleno por ahora: responde lo mismo que cuando lo está la base. */
    public static ApiException busy(String message, Duration espera) {
        return new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "BUSY", message, espera);
    }

    public HttpStatus getStatus() {
        return status;
    }

    public String getCode() {
        return code;
    }

    /** Cuánto esperar para repetirlo, o {@code null} si esperar no cambia nada. */
    public Duration getRetryAfter() {
        return retryAfter;
    }
}
