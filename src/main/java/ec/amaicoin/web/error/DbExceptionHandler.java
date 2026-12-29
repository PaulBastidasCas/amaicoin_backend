package ec.amaicoin.web.error;

import ec.amaicoin.db.error.DbErrorCode;
import jakarta.persistence.PersistenceException;
import java.sql.SQLException;
import java.util.Map;
import org.postgresql.util.PSQLException;
import org.postgresql.util.ServerErrorMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.TransactionException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * El único lugar que convierte un error de la base en una respuesta HTTP: un {@link ProblemDetail} con el campo
 * {@code code}. Incluye los errores de los triggers diferidos, que aparecen al confirmar la transacción.
 */
@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
public class DbExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(DbExceptionHandler.class);

    /** Datos repetidos que la persona puede entender y corregir. */
    private static final Map<String, String> REPETIDOS = Map.of(
            "orders_receipt_sha256_key", "Esa captura ya se usó en otro pedido",
            "uq_orders_deuna_reference", "Ese número de transacción ya está en otro pedido",
            "ex_schedule_cart_overlap", "Ese carrito ya tiene otra franja a esa hora",
            "uq_service_exception", "Ese día ya está marcado sin atención",
            "promotions_code_key", "Ya hay una promoción con ese código",
            "uq_vote_target_month", "Ya votaste por ese avatar este mes",
            "uq_avatar_equipped", "Ya llevas puesta esa prenda",
            "uq_users_email_lower", "Ya hay una cuenta con ese correo: búscala y cámbiale el rol",
            "uq_users_email_key", "Ya hay una cuenta con ese correo escrito de otra forma: búscala y cámbiale el rol",
            "users_cedula_key", "Esa cédula ya está registrada en otra cuenta: habla con el administrador");

    @ExceptionHandler({DataAccessException.class, TransactionException.class, PersistenceException.class, SQLException.class})
    public ResponseEntity<ProblemDetail> handle(Exception error) {
        DbErrorCode codigo = DbErrorCode.of(error);
        registrar(codigo, error);

        ProblemDetail cuerpo = ProblemDetail.forStatusAndDetail(codigo.status(), mensaje(codigo, error));
        cuerpo.setProperty("code", codigo.name());
        ResponseEntity.BodyBuilder respuesta = ResponseEntity.status(codigo.status());
        if (codigo.status() == HttpStatus.SERVICE_UNAVAILABLE) {
            respuesta.header(HttpHeaders.RETRY_AFTER, "2");
        }
        return respuesta.body(cuerpo);
    }

    /** Solo los AP0NN muestran el mensaje de la base: los demás nombran tablas y columnas. */
    private static String mensaje(DbErrorCode codigo, Exception error) {
        ServerErrorMessage detalle = DbErrorCode.findSqlException(error) instanceof PSQLException sql
                ? sql.getServerErrorMessage() : null;
        if (detalle != null && codigo.isBusinessRule() && detalle.getMessage() != null) {
            return detalle.getMessage();
        }
        if (detalle != null && codigo == DbErrorCode.DUPLICATE && detalle.getConstraint() != null) {
            return REPETIDOS.getOrDefault(detalle.getConstraint(), codigo.genericMessage());
        }
        return codigo.genericMessage();
    }

    /** De los datos repetidos o inválidos no se guarda el detalle: puede traer un correo o una cédula. */
    private static void registrar(DbErrorCode codigo, Exception error) {
        switch (codigo) {
            case PERMISSION_DENIED -> log.error("ALERTA: el backend intentó algo que su rol en la base no permite", error);
            case UNEXPECTED -> log.error("Error inesperado de la base", error);
            case BUSY, UNAVAILABLE -> log.warn("La base no pudo atender la petición: {}", codigo, error);
            default -> log.debug("La base rechazó la operación: {}", codigo);
        }
    }
}
