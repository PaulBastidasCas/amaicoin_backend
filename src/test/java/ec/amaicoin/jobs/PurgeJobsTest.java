package ec.amaicoin.jobs;

import static org.assertj.core.api.Assertions.assertThat;

import ec.amaicoin.config.AlertProperties;
import ec.amaicoin.db.api.commerce.CommerceDb;
import ec.amaicoin.db.api.security.SecurityDb;
import ec.amaicoin.files.LocalStorage;
import ec.amaicoin.mail.MailMessage;
import ec.amaicoin.mail.alert.OperationsAlert;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/** RNF-DIS-05 y RNF-PRV-06: las capturas traen datos bancarios, así que si alguna no se borra a su plazo, alguien se entera. */
class PurgeJobsTest {

    private final List<MailMessage> enviados = new ArrayList<>();
    private final OperationsAlert avisos = new OperationsAlert(enviados::add, new AlertProperties("jefe@example.com"));
    private final List<CommerceDb.StoredReceipt> vencidas = new ArrayList<>();

    /** Una base que solo sabe de capturas. */
    private final CommerceDb db = new CommerceDb(null) {
        @Override
        public List<StoredReceipt> receiptsToPurge(int limit) {
            return List.copyOf(vencidas.subList(0, Math.min(limit, vencidas.size())));
        }

        @Override
        public void markReceiptsPurged(List<UUID> orderIds) {
            vencidas.removeIf(captura -> orderIds.contains(captura.orderId()));
        }
    };

    @Test
    void siSeBorranTodasNoAvisa() {
        vencen(450, "buena");
        limpiar();
        assertThat(vencidas).isEmpty();
        assertThat(enviados).isEmpty();
    }

    @Test
    void siAlgunaNoSeBorraSigueConLasDemasYAvisa() {
        vencen(3, "mala");
        vencen(450, "buena");
        limpiar();
        assertThat(vencidas).hasSize(3).allMatch(captura -> captura.url().equals("mala"));
        assertThat(enviados).singleElement().satisfies(correo -> {
            assertThat(correo.subject()).isEqualTo("AmaiCoin: Quedaron capturas vencidas sin borrar");
            assertThat(correo.html()).contains("borrado de 3 capturas");
        });
    }

    @Test
    void siCloudinaryNoRespondeTerminaYAvisa() {
        vencen(300, "mala");
        limpiar();
        assertThat(vencidas).hasSize(300);
        assertThat(enviados).hasSize(1);
    }

    private void vencen(int cuantas, String direccion) {
        IntStream.range(0, cuantas).forEach(i -> vencidas.add(new CommerceDb.StoredReceipt(UUID.randomUUID(), direccion)));
    }

    private void limpiar() {
        new PurgeJobs(new JobRunner(avisos), new SecurityDb(null), db, new LocalStorage() {
            @Override
            public boolean deleteReceipt(String direccion) {
                return !"mala".equals(direccion);
            }
        }, avisos).purgeReceipts();
    }
}
