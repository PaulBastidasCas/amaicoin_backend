package ec.amaicoin.web.support;

import ec.amaicoin.config.PublicCacheProperties;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import org.springframework.stereotype.Component;

/**
 * Recuerda unos segundos las respuestas de las rutas públicas, que son iguales para todos: el catálogo y las promociones que ve un
 * invitado, las escuelas, los turnos, los textos legales y la configuración. A la entrada y a la salida las pide toda una escuela a la vez y cada una costaría
 * tres viajes a la base. Si muchas llegan juntas, una pregunta y las demás esperan su respuesta (RNF-REN-07).
 *
 * <p>Nunca para lo que depende de quién llama. Lo que muestra puede tener unos segundos: al pedir, la base revisa otra vez el stock y
 * el precio.
 */
@Component
public class PublicCache {

    /** Las claves llevan datos de la petición: sin un tope, inventarlas llenaría la memoria. */
    private static final int MAXIMO = 500;

    private record Guardado(Object respuesta, long vence) {
    }

    private final long nanos;
    private final Map<Object, Guardado> guardados = new ConcurrentHashMap<>();
    private final Map<Object, CompletableFuture<Object>> enCamino = new ConcurrentHashMap<>();

    public PublicCache(PublicCacheProperties opciones) {
        this.nanos = opciones.ttl().toNanos();
    }

    /**
     * @param clave la ruta y todo lo que cambia su respuesta
     * @param consulta se llama fuera de cualquier bloqueo; si falla, no se recuerda nada
     */
    @SuppressWarnings("unchecked")                      // cada clave empieza con su ruta, que siempre responde lo mismo
    public <T> T get(Object clave, Supplier<T> consulta) {
        if (nanos <= 0) {
            return consulta.get();
        }
        Guardado guardado = guardados.get(clave);
        if (guardado != null && guardado.vence() - System.nanoTime() > 0) {
            return (T) guardado.respuesta();
        }
        CompletableFuture<Object> propia = new CompletableFuture<>();
        CompletableFuture<Object> ajena = enCamino.putIfAbsent(clave, propia);
        if (ajena != null) {
            return (T) esperar(ajena, consulta);
        }
        try {
            T respuesta = consulta.get();
            guardar(clave, respuesta);
            propia.complete(respuesta);
            return respuesta;
        } catch (RuntimeException | Error ex) {
            propia.completeExceptionally(ex);
            throw ex;
        } finally {
            enCamino.remove(clave, propia);
        }
    }

    /** Si a la primera le fue mal, cada una pregunta por su cuenta: su error pudo ser solo suyo. */
    private static Object esperar(CompletableFuture<Object> ajena, Supplier<?> consulta) {
        try {
            return ajena.join();
        } catch (CompletionException ex) {
            return consulta.get();
        }
    }

    private void guardar(Object clave, Object respuesta) {
        long ahora = System.nanoTime();
        if (guardados.size() >= MAXIMO) {
            guardados.values().removeIf(viejo -> viejo.vence() - ahora <= 0);
        }
        if (guardados.size() < MAXIMO) {
            guardados.put(clave, new Guardado(respuesta, ahora + nanos));
        }
    }
}
