package ec.amaicoin.web;

import static org.assertj.core.api.Assertions.assertThat;

import ec.amaicoin.support.DatabaseTest;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;

/** Lo que resuelve Tomcat antes de los filtros y del controlador. Por eso usa el servidor de verdad y no MockMvc. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        RealServerTest.ESTRATEGIA + "=web-server", "amaicoin.rate-limit.public-requests-per-minute=3"})
class RealServerTest extends DatabaseTest {

    static final String ESTRATEGIA = "server.request.header.forwarded.strategy";

    @Value("${local.server.port}")
    private int puerto;

    private final HttpClient cliente = HttpClient.newHttpClient();

    /** RNF-SEG-08: detrás del proxy del hosting, nadie evita el límite por IP escribiendo otra. */
    @Test
    void inventarOtraIpNoEvitaElLimite() throws Exception {
        for (int i = 1; i <= 3; i++) {
            assertThat(llamar("198.51.100." + i, "203.0.113.7")).isEqualTo(404);
        }
        assertThat(llamar("198.51.100.4", "203.0.113.7")).isEqualTo(429);
        assertThat(llamar("198.51.100.4", "203.0.113.8")).isEqualTo(404);
    }

    @Test
    void produccionUsaEsaEstrategia() throws IOException {
        assertThat(new YamlPropertySourceLoader().load("prod", new ClassPathResource("application-prod.yml")))
                .singleElement().satisfies(prod -> assertThat(prod.getProperty(ESTRATEGIA)).hasToString("web-server"));
    }

    @Test
    void unFormularioCortadoEsCulpaDeQuienLoEnvia() throws Exception {
        HttpResponse<String> respuesta = cliente.send(peticion("/api/guest/orders/receipt")
                .header("Content-Type", "multipart/form-data; boundary=abc")
                .POST(HttpRequest.BodyPublishers.ofString("--abc\r\nContent-Disposition: form-da")).build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(respuesta.statusCode()).isEqualTo(400);
        assertThat(respuesta.body()).contains("\"code\":\"INVALID_REQUEST\"");
    }

    /** El proxy agrega al final la IP que ve; lo anterior lo pudo escribir cualquiera. */
    private int llamar(String inventada, String real) throws Exception {
        HttpRequest peticion = peticion("/api/public/no-existe")
                .header("X-Forwarded-For", inventada + ", " + real).build();
        return cliente.send(peticion, HttpResponse.BodyHandlers.discarding()).statusCode();
    }

    private HttpRequest.Builder peticion(String ruta) {
        return HttpRequest.newBuilder(URI.create("http://localhost:" + puerto + ruta));
    }
}
