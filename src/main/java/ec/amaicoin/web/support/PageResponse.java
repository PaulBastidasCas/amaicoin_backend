package ec.amaicoin.web.support;

import java.util.List;
import java.util.function.Function;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;

/** Una página de una lista. No trae el total: contarlo obligaría a recorrer toda la tabla. */
public record PageResponse<T>(List<T> items, int page, boolean hasNext) {

    private static final int MAX_FILAS = 100;
    private static final int MAX_PAGINA = 100_000;

    public static <E, T> PageResponse<T> of(Slice<E> pagina, Function<E, T> convertir) {
        return new PageResponse<>(pagina.map(convertir).getContent(), pagina.getNumber(), pagina.hasNext());
    }

    /** Las páginas empiezan en 0. Fuera de rango usa el valor permitido más cercano. */
    public static Pageable request(int page, int size) {
        return PageRequest.of(Math.clamp(page, 0, MAX_PAGINA), Math.clamp(size, 1, MAX_FILAS));
    }
}
