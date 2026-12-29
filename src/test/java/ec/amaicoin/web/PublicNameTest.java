package ec.amaicoin.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ec.amaicoin.web.error.ApiException;
import ec.amaicoin.web.support.PersonName;
import ec.amaicoin.web.support.PublicName;
import org.junit.jupiter.api.Test;

/** RF-AUT-01.5 y RF-PRI-01.6: lo que los demás leen en los rankings no lleva enlaces, ni teléfonos, ni parece de la tienda. */
class PublicNameTest {

    @Test
    void unAliasNormalSeGuardaComoSeEscribio() {
        for (String alias : new String[] {"Anita", "Anita 2010", "La Ñusta_7", "D'León-Núñez", "Ana M. Ruiz", "Badminton", "Ana D. Miño"}) {
            assertThat(PublicName.alias(alias)).isEqualTo(alias);
        }
        assertThat(PublicName.alias("  Anita ")).isEqualTo("Anita");
        assertThat(PublicName.alias(null)).isNull();
        assertThat(PublicName.alias("  ")).isNull();
        // La misma letra con tilde, escrita de dos maneras, queda igual.
        assertThat(PublicName.alias("Jose\u0301")).isEqualTo("Jos\u00e9");
    }

    @Test
    void unEnlaceUnTelefonoOUnNombreDeLaTiendaNo() {
        for (String alias : new String[] {"https://bit.ly/regalo", "t.me/gana", "premios.example", "ana@gmail.com", "<b>Ana</b>",
                "0991234567", "llama 09 91 2", "Admin", "soy ÁDM1N", "Amai Coin", "amaic0in oficial", "Soporte técnico",
                "\u0410dmin", "Ana\u200b"}) {
            assertThatThrownBy(() -> PublicName.alias(alias)).as(alias).isInstanceOf(ApiException.class)
                    .hasFieldOrPropertyWithValue("code", "INVALID_ALIAS");
        }
        assertThatThrownBy(() -> PublicName.checkFullName("Admin AmaiCoin")).isInstanceOf(ApiException.class)
                .hasFieldOrPropertyWithValue("code", "INVALID_NAME");
        PublicName.checkFullName("Ana D. Miño");
    }

    @Test
    void elNombreDeGoogleSeLimpiaPeroNoSeRechaza() {
        assertThat(PublicName.fromGoogle("María J. D'León-Núñez")).isEqualTo("María J. D'León-Núñez");
        assertThat(PublicName.fromGoogle("J.R. Pérez")).isEqualTo("J. R. Pérez");
        assertThat(PublicName.fromGoogle("https://estafa.example Entra ya")).isEqualTo("https estafa. example Entra ya");
        assertThat(PublicName.fromGoogle("Ana \uD83C\uDFAE 0991234567")).isEqualTo("Ana");
        assertThat(PublicName.fromGoogle("Ñ".repeat(200))).hasSize(120);
        for (String vacio : new String[] {null, "", "123", " . - "}) {
            assertThat(PublicName.fromGoogle(vacio)).isEqualTo(PublicName.SIN_NOMBRE);
        }
        for (String nombre : new String[] {"bit.ly/regalo", "a.b.c", "J.R. Pérez", "<script>", "x@y.z"}) {
            assertThat(PublicName.fromGoogle(nombre)).matches(PersonName.PATTERN);
        }
    }
}
