package ec.amaicoin.db.api;

import java.util.ArrayList;
import java.util.List;
import org.springframework.jdbc.core.DataClassRowMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

/**
 * Llama a una función de la base con sus parámetros por nombre. Los nombres se escriben en la clase de cada módulo, como
 * {@code CommerceDb}, nunca salen de una petición; los valores viajan aparte. Fuera de este paquete no se usa.
 */
public final class DbCall {

    private final String funcion;
    private final List<String> parametros = new ArrayList<>();
    private final List<Object> valores = new ArrayList<>();
    private String lectura;
    private String columna;

    private DbCall(String funcion) {
        this.funcion = funcion;
    }

    public static DbCall of(String funcion) {
        return new DbCall(funcion);
    }

    public DbCall with(String parametro, Object valor) {
        return agregar(parametro, "?", valor);
    }

    /** Sin valor no se envía, y rige el que la función tiene por defecto. */
    public DbCall withOptional(String parametro, Object valor) {
        return valor == null ? this : with(parametro, valor);
    }

    public DbCall withInet(String parametro, String ip) {
        return ip == null ? this : withCast(parametro, "inet", ip);
    }

    public DbCall withEnum(String parametro, String tipo, Enum<?> valor) {
        return withCast(parametro, tipo, valor.name());
    }

    public DbCall withOptionalEnum(String parametro, String tipo, Enum<?> valor) {
        return valor == null ? this : withEnum(parametro, tipo, valor);
    }

    /** Para los tipos de PostgreSQL que Java envía como texto. */
    public DbCall withCast(String parametro, String tipo, String valor) {
        return agregar(parametro, "?::" + tipo, valor);
    }

    /**
     * Lee el resultado con otra función, en la misma sentencia: {@code lectura} recibe esa columna de lo que devolvió la primera, que
     * sale además como {@code read_by}. Así las filas que la primera bloqueó no esperan otro viaje. La segunda tiene que ser VOLATILE
     * en la base: si no, no ve lo que la primera acaba de cambiar.
     */
    public DbCall andRead(String lectura, String columna) {
        this.lectura = lectura;
        this.columna = columna;
        return this;
    }

    /** La única fila que devuelve la función. */
    public <T> T one(JdbcTemplate jdbc, RowMapper<T> fila) {
        return jdbc.queryForObject(sql(), fila, valores.toArray());
    }

    /** Todas las filas, cada una en un registro con los nombres de las columnas. */
    public <T> List<T> list(JdbcTemplate jdbc, Class<T> registro) {
        return jdbc.query(sql(), DataClassRowMapper.newInstance(registro), valores.toArray());
    }

    public <T> List<T> list(JdbcTemplate jdbc, RowMapper<T> fila) {
        return jdbc.query(sql(), fila, valores.toArray());
    }

    /** Para las que se llaman por lo que hacen, no por lo que devuelven. */
    public void run(JdbcTemplate jdbc) {
        jdbc.query(sql(), fila -> { }, valores.toArray());
    }

    private String sql() {
        String llamada = funcion + "(" + String.join(", ", parametros) + ")";
        return lectura == null ? "SELECT * FROM " + llamada
                : "SELECT r." + columna + " AS read_by, d.* FROM " + llamada + " r CROSS JOIN LATERAL " + lectura + "(r." + columna + ") d";
    }

    private DbCall agregar(String parametro, String marca, Object valor) {
        parametros.add(parametro + " => " + marca);
        valores.add(valor);
        return this;
    }
}
