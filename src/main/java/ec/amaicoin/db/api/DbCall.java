package ec.amaicoin.db.api;

import java.util.ArrayList;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

/**
 * Llama a una función de la base con sus parámetros por nombre. Los nombres se escriben en {@link DbApi}, nunca salen
 * de una petición; los valores viajan aparte.
 */
final class DbCall {

    private final String funcion;
    private final List<String> parametros = new ArrayList<>();
    private final List<Object> valores = new ArrayList<>();

    private DbCall(String funcion) {
        this.funcion = funcion;
    }

    static DbCall of(String funcion) {
        return new DbCall(funcion);
    }

    DbCall with(String parametro, Object valor) {
        return agregar(parametro, "?", valor);
    }

    /** Sin valor no se envía, y rige el que la función tiene por defecto. */
    DbCall withOptional(String parametro, Object valor) {
        return valor == null ? this : with(parametro, valor);
    }

    DbCall withInet(String parametro, String ip) {
        return ip == null ? this : agregar(parametro, "?::inet", ip);
    }

    /** La única fila que devuelve la función. */
    <T> T one(JdbcTemplate jdbc, RowMapper<T> fila) {
        return jdbc.queryForObject("SELECT * FROM " + funcion + "(" + String.join(", ", parametros) + ")", fila,
                valores.toArray());
    }

    private DbCall agregar(String parametro, String marca, Object valor) {
        parametros.add(parametro + " => " + marca);
        valores.add(valor);
        return this;
    }
}
