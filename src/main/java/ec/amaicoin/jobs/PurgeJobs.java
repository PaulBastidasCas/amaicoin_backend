package ec.amaicoin.jobs;

import ec.amaicoin.db.api.DbApi;
import ec.amaicoin.db.api.DbApi.StoredReceipt;
import ec.amaicoin.db.channel.DbChannel;
import ec.amaicoin.files.FileStorage;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Borra lo que ya no hay que conservar: datos de seguridad viejos y capturas con el plazo vencido. */
@Component
public class PurgeJobs {

    private static final Logger log = LoggerFactory.getLogger(PurgeJobs.class);
    private static final int LOTE = 200;

    private final DbApi db;
    private final FileStorage archivos;

    public PurgeJobs(DbApi db, FileStorage archivos) {
        this.db = db;
        this.archivos = archivos;
    }

    @Scheduled(cron = "0 0 3 * * *", zone = "${amaicoin.scheduler.zone}")
    public void purgeSecurityData() {
        try (DbChannel.Scope canal = DbChannel.ADMIN.open()) {
            db.purgeSecurityData();
        }
    }

    /** Primero las borra del almacenamiento y después lo confirma en la base: si algo falla, se reintenta otro día. */
    @Scheduled(cron = "0 30 3 * * *", zone = "${amaicoin.scheduler.zone}")
    public void purgeReceipts() {
        try (DbChannel.Scope canal = DbChannel.ADMIN.open()) {
            boolean quedan = true;
            while (quedan) {
                List<StoredReceipt> lote = db.receiptsToPurge(LOTE);
                List<StoredReceipt> borradas = lote.stream()
                        .filter(captura -> archivos.deleteReceipt(captura.url())).toList();
                db.markReceiptsPurged(borradas.stream().map(StoredReceipt::orderId).toList());
                if (borradas.size() < lote.size()) {
                    log.warn("No se pudieron borrar {} capturas vencidas", lote.size() - borradas.size());
                }
                quedan = lote.size() == LOTE && borradas.size() == LOTE;
            }
        }
    }
}
