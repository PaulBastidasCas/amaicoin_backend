package ec.amaicoin.support;

import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

/** Hace de Google en las pruebas: publica sus claves en un servidor local y firma ID tokens con ellas. */
public final class FakeGoogle {

    public static final String CLIENTE = "cliente-de-prueba";

    private static final String CLAVE = "clave-1";
    private static final KeyPair CLAVES = nuevasClaves();
    private static final AtomicInteger CONSULTAS = new AtomicInteger();
    private static final HttpServer SERVIDOR = publicar();

    private FakeGoogle() {
    }

    public static String jwkSetUri() {
        return "http://127.0.0.1:" + SERVIDOR.getAddress().getPort() + "/certs";
    }

    /** Cuántas veces se pidieron las claves. */
    public static int consultas() {
        return CONSULTAS.get();
    }

    /** Un ID token válido de una cuenta de Gmail. */
    public static String idToken(String sub, String email) {
        return idToken(sub, email, datos -> { });
    }

    /** Un ID token firmado por Google, con los cambios que haga falta probar. */
    public static String idToken(String sub, String email, Consumer<JwtClaimsSet.Builder> cambios) {
        return firmar(CLAVES, CLAVE, sub, email, cambios);
    }

    /** Dice ser de Google, pero lo firmó otro. */
    public static String idTokenFalsificado(String sub, String email) {
        return firmar(nuevasClaves(), CLAVE, sub, email, datos -> { });
    }

    /** Firmado con una clave que Google no publica. */
    public static String idTokenConClaveDesconocida(String sub, String email) {
        return firmar(nuevasClaves(), "otra-clave", sub, email, datos -> { });
    }

    private static String firmar(KeyPair claves, String clave, String sub, String email,
            Consumer<JwtClaimsSet.Builder> cambios) {
        Instant ahora = Instant.now();
        JwtClaimsSet.Builder datos = JwtClaimsSet.builder()
                .issuer("https://accounts.google.com").audience(List.of(CLIENTE)).subject(sub)
                .issuedAt(ahora).expiresAt(ahora.plusSeconds(3600))
                .claim("email", email).claim("email_verified", true).claim("name", "Ana Prueba");
        cambios.accept(datos);
        JwtEncoder firma = NimbusJwtEncoder
                .withKeyPair((RSAPublicKey) claves.getPublic(), (RSAPrivateKey) claves.getPrivate())
                .jwkPostProcessor(publica -> publica.keyID(clave)).build();
        return firma.encode(JwtEncoderParameters.from(datos.build())).getTokenValue();
    }

    private static HttpServer publicar() {
        byte[] certificados = new JWKSet(new RSAKey.Builder((RSAPublicKey) CLAVES.getPublic()).keyID(CLAVE).build())
                .toString().getBytes(StandardCharsets.UTF_8);
        try {
            HttpServer servidor = HttpServer.create(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 0);
            servidor.createContext("/certs", peticion -> {
                CONSULTAS.incrementAndGet();
                peticion.getResponseHeaders().add("Content-Type", "application/json");
                peticion.sendResponseHeaders(200, certificados.length);
                try (OutputStream cuerpo = peticion.getResponseBody()) {
                    cuerpo.write(certificados);
                }
            });
            // Desde un hilo daemon, el servidor también lo es y no impide que Maven termine.
            Thread arranque = Thread.ofPlatform().daemon().start(servidor::start);
            arranque.join();
            return servidor;
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(ex);
        }
    }

    private static KeyPair nuevasClaves() {
        try {
            KeyPairGenerator generador = KeyPairGenerator.getInstance("RSA");
            generador.initialize(2048);
            return generador.generateKeyPair();
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException(ex);
        }
    }
}
