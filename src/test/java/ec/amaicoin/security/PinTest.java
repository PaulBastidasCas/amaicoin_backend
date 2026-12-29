package ec.amaicoin.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ec.amaicoin.support.ApiTest;
import ec.amaicoin.support.CorreosDePrueba;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;

/** RF-AUT-05 y CP-71: crear, confirmar, cambiar, bloquear y recuperar el PIN de la billetera. */
class PinTest extends ApiTest {

    @Autowired
    private CorreosDePrueba correos;

    private String sub;
    private String email;
    private Dispositivo ana;

    @BeforeEach
    void preparar() throws Exception {
        sub = UUID.randomUUID().toString();
        email = sub + "@gmail.com";
        ana = ingresar(sub, email);
    }

    @Test
    void cambiarloExigeConfirmarElActual() throws Exception {
        estado().andExpect(jsonPath("$.hasPin").value(false));
        confirmar("4826").andExpect(status().isPreconditionRequired()).andExpect(jsonPath("$.code").value("AP018"));
        for (String facil : new String[] {"1111", "1234", "987654"}) {
            definir(facil).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("WEAK_PIN"));
        }
        for (String malo : new String[] {"482", "4826157", "48a6"}) {
            definir(malo).andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors[0].field").value("pin"));
        }

        definir("4826").andExpect(status().isNoContent());
        definir("7391").andExpect(status().isPreconditionRequired()).andExpect(jsonPath("$.code").value("AP018"));
        confirmar("0000").andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("WRONG_PIN"))
                .andExpect(jsonPath("$.detail").value("PIN incorrecto: te quedan 2 intentos"));
        confirmar("4826").andExpect(status().isOk()).andExpect(jsonPath("$.confirmedUntil").isNotEmpty());
        estado().andExpect(jsonPath("$.hasPin").value(true)).andExpect(jsonPath("$.confirmedUntil").isNotEmpty());
        definir("7391").andExpect(status().isNoContent());
        confirmar("7391").andExpect(status().isOk());
        assertThat(consultaComoPropietario("SELECT pin_hash FROM user_credentials WHERE user_id = '" + ana.usuario() + "'"))
                .startsWith("{argon2}$argon2id$");
    }

    @Test
    void alTercerFalloSeBloqueaYElCorreoPermiteDefinirOtro() throws Exception {
        definir("4826").andExpect(status().isNoContent());
        confirmar("4826").andExpect(status().isOk());
        confirmar("1357").andExpect(status().isForbidden());
        confirmar("1357").andExpect(status().isForbidden())
                .andExpect(jsonPath("$.detail").value("PIN incorrecto: te queda 1 intento"));
        confirmar("1357").andExpect(status().isLocked()).andExpect(jsonPath("$.code").value("AP019"));
        confirmar("4826").andExpect(status().isLocked());
        estado().andExpect(jsonPath("$.locked").value(true)).andExpect(jsonPath("$.confirmedUntil").isEmpty());

        String token = correos.token(email);
        assertThat(correos.sinMas(email)).isTrue();
        restablecer(token, "1234").andExpect(status().isBadRequest());
        restablecer(token, "7391").andExpect(status().isNoContent());
        restablecer(token, "7391").andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("AP020"));
        confirmar("7391").andExpect(status().isOk());
    }

    @Test
    void quienLoOlvidoPideUnEnlace() throws Exception {
        pedirEnlace().andExpect(status().isAccepted());
        assertThat(correos.sinMas(email)).isTrue();
        definir("4826").andExpect(status().isNoContent());
        pedirEnlace().andExpect(status().isAccepted());
        restablecer(correos.token(email), "7391").andExpect(status().isNoContent());
        confirmar("7391").andExpect(status().isOk());
        api.perform(get("/api/account/pin")).andExpect(status().isUnauthorized());
    }

    /** RF-AUT-05.7: confirmarlo en el teléfono no habilita el navegador que quedó abierto en otra parte. */
    @Test
    void loConfirmadoValeSoloEnEsaSesion() throws Exception {
        definir("4826").andExpect(status().isNoContent());
        confirmar("4826").andExpect(status().isOk());
        Dispositivo telefono = ana;
        ana = ingresar(sub, email);
        estado().andExpect(jsonPath("$.hasPin").value(true)).andExpect(jsonPath("$.confirmedUntil").isEmpty())
                .andExpect(jsonPath("$.recentLogin").value(true));
        definir("7391").andExpect(status().isPreconditionRequired()).andExpect(jsonPath("$.code").value("AP018"));
        ana = telefono;
        estado().andExpect(jsonPath("$.confirmedUntil").isNotEmpty());
    }

    private ResultActions estado() throws Exception {
        return api.perform(con(ana, get("/api/account/pin"))).andExpect(status().isOk());
    }

    private ResultActions definir(String pin) throws Exception {
        return definirPin(ana, pin);
    }

    private ResultActions confirmar(String pin) throws Exception {
        return confirmarPin(ana, pin);
    }

    private ResultActions pedirEnlace() throws Exception {
        return api.perform(con(ana, post("/api/account/pin/reset-link")));
    }

    private ResultActions restablecer(String token, String pin) throws Exception {
        return api.perform(conJson(post("/api/auth/reset-pin"),
                "{\"token\":\"%s\",\"pin\":\"%s\"}".formatted(token, pin)));
    }
}
