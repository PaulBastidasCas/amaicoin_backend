package ec.amaicoin.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import ec.amaicoin.config.GoogleProperties;
import ec.amaicoin.security.auth.infrastructure.GoogleIdTokenVerifier;
import ec.amaicoin.support.FakeGoogle;
import ec.amaicoin.web.error.ApiException;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

/** Cómo se leen las claves públicas de Google (RNF-INT-01), sin levantar la aplicación. */
class GoogleIdTokenVerifierTest {

    private static final String SUB = "1234567890";
    private static final String EMAIL = "ana@gmail.com";

    @Test
    void unTokenInventadoNoHaceLlamarAGoogleEnCadaIntento() {
        GoogleIdTokenVerifier google = verificador(FakeGoogle.jwkSetUri());
        int antes = FakeGoogle.consultas();
        String inventado = FakeGoogle.idTokenConClaveDesconocida(SUB, EMAIL);
        rechazado(google, inventado, HttpStatus.UNAUTHORIZED);
        for (int i = 0; i < 20; i++) {
            rechazado(google, inventado, HttpStatus.SERVICE_UNAVAILABLE);
        }
        assertThat(FakeGoogle.consultas() - antes).isEqualTo(2);
        // Mientras tanto, los demás siguen entrando con las claves ya guardadas.
        assertThat(google.verify(FakeGoogle.idToken(SUB, EMAIL)).email()).isEqualTo(EMAIL);
        assertThat(FakeGoogle.consultas() - antes).isEqualTo(2);
    }

    @Test
    void siGoogleNoRespondeSePideIntentarMasTarde() {
        rechazado(verificador("http://127.0.0.1:1/certs"), FakeGoogle.idToken(SUB, EMAIL), HttpStatus.SERVICE_UNAVAILABLE);
    }

    private static GoogleIdTokenVerifier verificador(String claves) {
        return new GoogleIdTokenVerifier(new GoogleProperties(FakeGoogle.CLIENTE, claves));
    }

    private static void rechazado(GoogleIdTokenVerifier google, String idToken, HttpStatus estado) {
        assertThatExceptionOfType(ApiException.class).isThrownBy(() -> google.verify(idToken))
                .satisfies(error -> assertThat(error.getStatus()).isEqualTo(estado));
    }
}
