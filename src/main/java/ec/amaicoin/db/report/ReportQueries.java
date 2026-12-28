package ec.amaicoin.db.report;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.DataClassRowMapper;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Las consultas de {@code reports/consultas_reportes.sql}, por su nombre. Van dentro de una transacción con el actor
 * declarado: por la RLS, solo un administrador ve los datos de todos.
 */
@Component
public class ReportQueries {

    private static final String ARCHIVO = "reports/consultas_reportes.sql";
    private static final Pattern NOMBRE = Pattern.compile("(?m)^-- name: (\\w+)\\R");

    private final NamedParameterJdbcTemplate jdbc;
    private final Map<String, String> consultas = new HashMap<>();

    public ReportQueries(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
        separar(leer());
    }

    /** Cada fila, en un registro con los nombres de las columnas. */
    public <T> List<T> list(String nombre, Class<T> registro, Map<String, ?> parametros) {
        return list(nombre, DataClassRowMapper.newInstance(registro), parametros);
    }

    public <T> List<T> list(String nombre, RowMapper<T> fila, Map<String, ?> parametros) {
        return jdbc.query(sql(nombre), parametros, fila);
    }

    /** Solo las filas cuya fecha, que es la primera columna, está entre las dos. De la más nueva a la más antigua. */
    public <T> List<T> listBetween(String nombre, String columna, Class<T> registro, LocalDate desde, LocalDate hasta) {
        String acotada = "SELECT * FROM (\n" + sql(nombre) + "\n) r WHERE r." + columna
                + " BETWEEN :desde AND :hasta ORDER BY 1 DESC, 2, 3";
        return jdbc.query(acotada, Map.of("desde", desde, "hasta", hasta), DataClassRowMapper.newInstance(registro));
    }

    private String sql(String nombre) {
        String consulta = consultas.get(nombre);
        if (consulta == null) {
            throw new IllegalArgumentException("No hay una consulta llamada " + nombre + " en " + ARCHIVO);
        }
        return consulta;
    }

    private void separar(String archivo) {
        List<MatchResult> nombres = NOMBRE.matcher(archivo).results().toList();
        for (int i = 0; i < nombres.size(); i++) {
            int fin = i + 1 < nombres.size() ? nombres.get(i + 1).start() : archivo.length();
            String consulta = archivo.substring(nombres.get(i).end(), fin).strip();
            if (!consulta.endsWith(";")) {
                throw new IllegalStateException("La consulta " + nombres.get(i).group(1) + " no termina en punto y coma");
            }
            consultas.put(nombres.get(i).group(1), consulta.substring(0, consulta.length() - 1));
        }
    }

    private static String leer() {
        try {
            return new ClassPathResource(ARCHIVO).getContentAsString(StandardCharsets.UTF_8);
        } catch (IOException ex) {
            throw new UncheckedIOException("Falta " + ARCHIVO, ex);
        }
    }
}
