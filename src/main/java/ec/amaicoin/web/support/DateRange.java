package ec.amaicoin.web.support;

import ec.amaicoin.web.error.ApiException;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import org.springframework.http.HttpStatus;

/** Los días de un reporte, incluidos los dos extremos. Tiene un tope para no recorrer la tabla entera. */
public record DateRange(LocalDate from, LocalDate to) {

    private static final int DIAS_POR_DEFECTO = 30;
    private static final int MAX_DIAS = 366;

    /** Sin {@code hasta}, termina hoy. Sin {@code desde}, abarca 30 días. */
    public static DateRange of(LocalDate desde, LocalDate hasta, LocalDate hoy) {
        LocalDate fin = hasta != null ? hasta : hoy;
        LocalDate inicio = desde != null ? desde : fin.minusDays(DIAS_POR_DEFECTO - 1L);
        long dias = ChronoUnit.DAYS.between(inicio, fin) + 1;
        if (dias < 1 || dias > MAX_DIAS) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_RANGE", "Elige un rango de 1 a 366 días");
        }
        return new DateRange(inicio, fin);
    }
}
