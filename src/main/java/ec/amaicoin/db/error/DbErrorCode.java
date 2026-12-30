package ec.amaicoin.db.error;

import java.sql.SQLException;
import java.sql.SQLTransientConnectionException;
import java.util.Set;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpStatus;

/** Los errores de la base y el estado HTTP con el que se responden (SAD 6.6). El nombre es el código que lee la PWA. */
public enum DbErrorCode {

    /** Transición de estado inválida. */
    AP001(HttpStatus.CONFLICT),
    /** Dato inmutable o fuera del libro. */
    AP002(HttpStatus.CONFLICT),
    /** Cliente bloqueado o no elegible. */
    AP003(HttpStatus.FORBIDDEN),
    /** Código físico inválido. */
    AP004(HttpStatus.BAD_REQUEST),
    /** Voto inválido. */
    AP005(HttpStatus.BAD_REQUEST),
    /** Saldo insuficiente. */
    AP006(HttpStatus.CONFLICT),
    /** Pedido o producto inconsistente. */
    AP007(HttpStatus.BAD_REQUEST),
    /** Stock insuficiente. */
    AP008(HttpStatus.CONFLICT),
    /** Giro de la ruleta no disponible. */
    AP009(HttpStatus.CONFLICT),
    /** Actor no autorizado. */
    AP010(HttpStatus.FORBIDDEN),
    /** Premio o edición no disponible. */
    AP011(HttpStatus.CONFLICT),
    /** Turno, caja o plazo de retiro. */
    AP012(HttpStatus.CONFLICT),
    /** Límite, ajuste o devolución inválida. */
    AP013(HttpStatus.CONFLICT),
    /** Promoción, Pase o medio de pago. */
    AP014(HttpStatus.CONFLICT),
    /** Partida del juego inválida. */
    AP015(HttpStatus.CONFLICT),
    /** Configuración inválida. */
    AP016(HttpStatus.BAD_REQUEST),
    /** Falta aceptar o publicar el reglamento. */
    AP017(HttpStatus.FORBIDDEN),
    /** Falta el PIN, confirmarlo o volver a ingresar. */
    AP018(HttpStatus.PRECONDITION_REQUIRED),
    /** Contraseña o PIN bloqueados. */
    AP019(HttpStatus.LOCKED),
    /** Enlace o sesión inválidos. */
    AP020(HttpStatus.UNAUTHORIZED),
    /** Se puede hacer, pero hay que confirmarlo: la PWA pregunta y repite la llamada con {@code confirmed}. */
    AP021(HttpStatus.CONFLICT),
    /** Un invitado pide algo que solo se compra con una cuenta: la PWA lo lleva a crearla. */
    AP022(HttpStatus.FORBIDDEN),

    /** Unicidad o franjas que se cruzan. */
    DUPLICATE(HttpStatus.CONFLICT, "Ese dato ya está registrado o se cruza con otro", "23505", "23P01"),
    /** Dato con formato, tamaño o referencia inválidos; también toda la clase 22. */
    INVALID_DATA(HttpStatus.BAD_REQUEST, "Hay un dato inválido o incompleto", "23502", "23503", "23514"),
    /** El backend intentó algo que su rol no permite: es un error de programación o un ataque. */
    PERMISSION_DENIED(HttpStatus.FORBIDDEN, "No tienes permiso para hacer esto", "42501"),
    /** Otra persona cambió la fila entre que se leyó y se guardó. */
    VERSION_CONFLICT(HttpStatus.CONFLICT, "Alguien cambió este dato mientras lo editabas: vuelve a cargarlo"),
    /** Interbloqueo, espera de un bloqueo o consulta demasiado larga: se puede reintentar. */
    BUSY(HttpStatus.SERVICE_UNAVAILABLE, "El sistema está ocupado: inténtalo de nuevo", "40001", "40P01", "55P03", "57014"),
    /** No hay conexión con la base; también las clases 08 y 53. */
    UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "El servicio no está disponible: inténtalo en un momento", "57P01", "57P02", "57P03"),
    /** Cualquier otro error. */
    UNEXPECTED(HttpStatus.INTERNAL_SERVER_ERROR, "Ocurrió un error inesperado");

    /** Serialización, interbloqueo y espera de un bloqueo. */
    private static final Set<String> CHOQUES = Set.of("40001", "40P01", "55P03");

    private final HttpStatus status;
    private final String genericMessage;
    private final Set<String> sqlStates;

    /** Error de negocio: el código es el propio SQLSTATE y el mensaje lo escribe la base. */
    DbErrorCode(HttpStatus status) {
        this.status = status;
        this.genericMessage = "No se pudo completar la operación";
        this.sqlStates = Set.of(name());
    }

    DbErrorCode(HttpStatus status, String genericMessage, String... sqlStates) {
        this.status = status;
        this.genericMessage = genericMessage;
        this.sqlStates = Set.of(sqlStates);
    }

    public HttpStatus status() {
        return status;
    }

    /** Lo que se responde cuando el mensaje de la base no es para el cliente. */
    public String genericMessage() {
        return genericMessage;
    }

    /** Los AP0NN: su mensaje ya está escrito para quien usa la aplicación. */
    public boolean isBusinessRule() {
        return sqlStates.contains(name());
    }

    /** Busca la causa en toda la cadena: Spring y Hibernate envuelven el error original. */
    public static DbErrorCode of(Throwable error) {
        SQLException sql = findSqlException(error);
        if (sql != null) {
            return ofSql(sql);
        }
        for (Throwable t = error; t != null; t = t.getCause()) {
            if (t instanceof OptimisticLockingFailureException) {
                return VERSION_CONFLICT;
            }
        }
        return UNEXPECTED;
    }

    /** El error de PostgreSQL que originó la excepción, o {@code null}. */
    public static SQLException findSqlException(Throwable error) {
        for (Throwable t = error; t != null; t = t.getCause()) {
            if (t instanceof SQLException sql) {
                return sql;
            }
        }
        return null;
    }

    /** Chocó con otra transacción y repetirla puede funcionar. */
    public static boolean isConflict(Throwable error) {
        SQLException sql = findSqlException(error);
        return sql != null && CHOQUES.contains(String.valueOf(sql.getSQLState()));
    }

    private static DbErrorCode ofSql(SQLException error) {
        String estado = error.getSQLState();
        if (estado != null) {
            for (DbErrorCode codigo : values()) {
                if (codigo.sqlStates.contains(estado)) {
                    return codigo;
                }
            }
            if (estado.startsWith("22")) {
                return INVALID_DATA;
            }
            if (estado.startsWith("08") || estado.startsWith("53")) {
                return UNAVAILABLE;
            }
        }
        // Hikari: pasó el tiempo de espera sin una conexión libre.
        return error instanceof SQLTransientConnectionException ? UNAVAILABLE : UNEXPECTED;
    }
}
