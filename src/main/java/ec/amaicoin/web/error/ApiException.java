package ec.amaicoin.web.error;

import org.springframework.http.HttpStatus;

/** Un rechazo que decide Java, no la base: la PWA recibe el estado, el código y un mensaje para mostrar. */
public class ApiException extends RuntimeException {

    private final HttpStatus status;
    private final String code;

    public ApiException(HttpStatus status, String code, String message) {
        super(message);
        this.status = status;
        this.code = code;
    }

    public HttpStatus getStatus() {
        return status;
    }

    public String getCode() {
        return code;
    }
}
