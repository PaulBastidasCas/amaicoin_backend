package ec.amaicoin.db;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ec.amaicoin.support.DatabaseTest;
import ec.amaicoin.support.ServicioConReintento;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** RNF-REN-04: un interbloqueo se repite en otra transacción; lo demás, no. */
class DbRetryTest extends DatabaseTest {

    @Autowired
    ServicioConReintento servicio;

    private final List<String> transacciones = new ArrayList<>();

    @Test
    void unInterbloqueoSeRepiteEnOtraTransaccion() {
        assertThat(servicio.ejecutar(2, "40P01", transacciones)).hasSize(3).doesNotHaveDuplicates();
    }

    @Test
    void siPersisteLlegaElErrorOriginal() {
        assertThatThrownBy(() -> servicio.ejecutar(100, "55P03", transacciones))
                .isInstanceOf(ServicioConReintento.falla());
        assertThat(transacciones).hasSize(4);
    }

    @Test
    void unRechazoDelNegocioNoSeRepite() {
        assertThatThrownBy(() -> servicio.ejecutar(100, "AP008", transacciones))
                .isInstanceOf(ServicioConReintento.falla());
        assertThat(transacciones).hasSize(1);
    }
}
