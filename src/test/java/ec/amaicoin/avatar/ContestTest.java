package ec.amaicoin.avatar;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ec.amaicoin.support.StoreTest;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

/** RF-AVA-02: un voto al mes por el avatar de otro estudiante. */
class ContestTest extends StoreTest {

    @Test
    void cadaEstudianteVotaUnaVezAlMes() throws Exception {
        Dispositivo ana = nuevoEstudiante();
        Dispositivo eva = nuevoEstudiante();
        concurso(ana).andExpect(jsonPath("$.votesLeft").value(1)).andExpect(jsonPath("$.mine").isEmpty());
        votar(ana, ana.usuario()).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("SELF_VOTE"));
        votar(ana, UUID.randomUUID()).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("AP005"));

        votar(ana, eva.usuario()).andExpect(status().isNoContent());
        votar(ana, nuevoEstudiante().usuario()).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Ya usaste tus votos de este mes"));
        concurso(ana).andExpect(jsonPath("$.votesLeft").value(0)).andExpect(jsonPath("$.top").isNotEmpty())
                .andExpect(jsonPath("$.top[0].entry.publicName").isNotEmpty())
                .andExpect(jsonPath("$.top[0].entry.avatar").isNotEmpty());
        concurso(eva).andExpect(jsonPath("$.votesLeft").value(1)).andExpect(jsonPath("$.mine.votes").value(1));
        api.perform(con(ana, get("/api/student/rankings/podiums/avatar"))).andExpect(status().isOk());
    }

    @Test
    void losCandidatosVienenConSuAvatarYSiempreEnElMismoOrden() throws Exception {
        Dispositivo ana = nuevoEstudiante();
        nuevoEstudiante();
        nuevoEstudiante();
        String primero = valor(candidatos(ana, 0).andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.hasNext").value(true)).andExpect(jsonPath("$.items[0].avatar").isNotEmpty())
                .andExpect(jsonPath("$.items[0].votedByMe").value(false))
                .andExpect(jsonPath("$.items[0].email").doesNotExist())
                .andExpect(jsonPath("$.items[0].userId").value(not(ana.usuario().toString())))
                .andReturn().getResponse(), "userId");
        candidatos(ana, 0).andExpect(jsonPath("$.items[0].userId").value(primero));
        candidatos(ana, 1).andExpect(jsonPath("$.items[0].userId").value(not(primero)));
    }

    @Test
    void unaCuentaBloqueadaNoEsCandidata() throws Exception {
        UUID eva = nuevoEstudiante().usuario();
        String perfiles = "SELECT count(*) FROM vw_public_profiles WHERE user_id = '" + eva + "'";
        assertThat(consultaComoPropietario(perfiles)).isEqualTo("1");
        comoAdministrador("UPDATE users SET is_blocked = TRUE, blocked_at = now() WHERE id = ? RETURNING id::text", eva);
        assertThat(consultaComoPropietario(perfiles)).isEqualTo("0");
        votar(nuevoEstudiante(), eva).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("AP005"));
    }

    /** Registrarse no exige abrir el correo: hasta confirmarlo, nadie ve el nombre que alguien escribió. */
    @Test
    void unaCuentaSinConfirmarNoEsCandidata() throws Exception {
        String email = "nadie." + UUID.randomUUID() + "@example.com";
        api.perform(conJson(post("/api/auth/register"), "{\"email\":\"" + email + "\",\"fullName\":\"Insulto Grave\"}"))
                .andExpect(status().isAccepted());
        String cuenta = consultaComoPropietario("SELECT id FROM users WHERE email = '" + email + "'");
        assertThat(consultaComoPropietario("SELECT count(*) FROM vw_public_profiles WHERE user_id = '" + cuenta + "'"))
                .isEqualTo("0");
        votar(nuevoEstudiante(), UUID.fromString(cuenta)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("AP005"));
    }

    private ResultActions concurso(Dispositivo quien) throws Exception {
        return api.perform(con(quien, get("/api/student/avatar-contest"))).andExpect(status().isOk());
    }

    private ResultActions candidatos(Dispositivo quien, int pagina) throws Exception {
        return api.perform(con(quien, get("/api/student/avatar-contest/candidates").param("page", "" + pagina)
                .param("size", "1"))).andExpect(status().isOk());
    }

    private ResultActions votar(Dispositivo quien, UUID candidato) throws Exception {
        return api.perform(con(quien, conJson(post("/api/student/avatar-contest/votes"),
                "{\"userId\":\"" + candidato + "\"}")));
    }
}
