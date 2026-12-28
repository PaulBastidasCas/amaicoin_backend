package ec.amaicoin.db.api;

import java.util.ArrayList;
import java.util.List;
import org.springframework.jdbc.core.DataClassRowMapper;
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
        return ip == null ? this : withCast(parametro, "inet", ip);
    }

    DbCall withEnum(String parametro, String tipo, Enum<?> valor) {
        return withCast(parametro, tipo, valor.name());
    }

    DbCall withOptionalEnum(String parametro, String tipo, Enum<?> valor) {
        return valor == null ? this : withEnum(parametro, tipo, valor);
    }

    /** Para los tipos de PostgreSQL que Java envía como texto. */
    DbCall withCast(String parametro, String tipo, String valor) {
        return agregar(parametro, "?::" + tipo, valor);
    }

    /** La única fila que devuelve la función. */
    <T> T one(JdbcTemplate jdbc, RowMapper<T> fila) {
        return jdbc.queryForObject(sql(), fila, valores.toArray());
    }

    /** Todas las filas, cada una en un registro con los nombres de las columnas. */
    <T> List<T> list(JdbcTemplate jdbc, Class<T> registro) {
        return jdbc.query(sql(), DataClassRowMapper.newInstance(registro), valores.toArray());
    }

    <T> List<T> list(JdbcTemplate jdbc, RowMapper<T> fila) {
        return jdbc.query(sql(), fila, valores.toArray());
    }

    /** Para las que se llaman por lo que hacen, no por lo que devuelven. */
    void run(JdbcTemplate jdbc) {
        jdbc.query(sql(), fila -> { }, valores.toArray());
    }

    private String sql() {
        return "SELECT * FROM " + funcion + "(" + String.join(", ", parametros) + ")";
    }

    private DbCall agregar(String parametro, String marca, Object valor) {
        parametros.add(parametro + " => " + marca);
        valores.add(valor);
        return this;
    }
}
