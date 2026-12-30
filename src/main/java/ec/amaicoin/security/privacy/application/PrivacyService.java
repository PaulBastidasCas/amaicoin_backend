package ec.amaicoin.security.privacy.application;

import ec.amaicoin.db.api.security.SecurityDb;
import ec.amaicoin.db.error.DbRetry;
import ec.amaicoin.domain.entity.security.AppUser;
import ec.amaicoin.domain.repository.security.AppUserRepository;
import ec.amaicoin.security.privacy.infrastructure.PendingMatters;
import ec.amaicoin.security.privacy.infrastructure.PendingMattersReader;
import ec.amaicoin.web.error.ApiException;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Eliminar los datos personales de quien lo pide (RF-PRI-01.3). Su contabilidad se conserva sin su nombre. Las capturas de
 * sus pagos las borra la tarea de la madrugada siguiente.
 */
@Service
@DbRetry
@Transactional
public class PrivacyService {

    private final SecurityDb db;
    private final AppUserRepository usuarios;
    private final PendingMattersReader pendientes;

    public PrivacyService(SecurityDb db, AppUserRepository usuarios, PendingMattersReader pendientes) {
        this.db = db;
        this.usuarios = usuarios;
        this.pendientes = pendientes;
    }

    @Transactional(readOnly = true)
    public PendingMatters pending(UUID userId) {
        buscar(userId);
        return pendientes.read(userId);
    }

    /**
     * No se puede deshacer: la base exige un ingreso reciente y el PIN.
     *
     * @param email el de la cuenta, escrito otra vez, para no eliminar la de otra persona
     */
    public void anonymize(UUID adminId, UUID userId, String email, String notaDelSaldo) {
        if (adminId.equals(userId)) {
            throw new ApiException(HttpStatus.CONFLICT, "OWN_ACCOUNT", "Tu propia cuenta la elimina otro administrador");
        }
        if (!buscar(userId).getEmail().equalsIgnoreCase(email.strip())) {
            throw new ApiException(HttpStatus.CONFLICT, "EMAIL_MISMATCH", "Ese no es el correo de la cuenta que elegiste");
        }
        db.anonymizeUser(userId, notaDelSaldo);
    }

    private AppUser buscar(UUID userId) {
        return usuarios.findById(userId).filter(usuario -> usuario.getAnonymizedAt() == null).orElseThrow(() ->
                new ApiException(HttpStatus.NOT_FOUND, "USER_NOT_FOUND", "Esa cuenta no existe o ya se eliminó"));
    }
}
