package ec.amaicoin.gamification.code.application;

import ec.amaicoin.db.api.gamification.GamificationDb;
import ec.amaicoin.db.api.gamification.RedeemedCodeRow;
import ec.amaicoin.db.error.DbRetry;
import ec.amaicoin.domain.entity.gamification.PhysicalCode;
import ec.amaicoin.domain.repository.gamification.PhysicalCodeRepository;
import ec.amaicoin.web.error.ApiException;
import ec.amaicoin.web.support.PageResponse;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Los códigos impresos que vienen con una compra (RF-GAM-04). Entregan solo cosas digitales. */
@Service
@DbRetry
@Transactional
public class CodeService {

    private final GamificationDb db;
    private final PhysicalCodeRepository codigos;

    public CodeService(GamificationDb db, PhysicalCodeRepository codigos) {
        this.db = db;
        this.codigos = codigos;
    }

    /** No distingue mayúsculas, espacios ni guiones. */
    public RedeemedCodeRow redeem(UUID userId, String codigo) {
        return db.redeemCode(userId, codigo);
    }

    /** Crea el lote y devuelve los códigos, listos para imprimir. Los de TiendaCoin exigen un ingreso reciente y el PIN. */
    public List<String> generate(CodeBatch lote) {
        return db.generateCodes(lote.productId(), lote.count(), lote.quantity(), lote.expiresAt(),
                lote.maxRedemptions(), lote.prefix(), lote.storeCoin());
    }

    /** Del último creado al primero. */
    @Transactional(readOnly = true)
    public PageResponse<CodeDetail> list(Pageable pagina) {
        return PageResponse.of(codigos.findAllByOrderByCreatedAtDescCodeAsc(pagina), CodeDetail::of);
    }

    /** Lo único que cambia de un código ya creado. */
    public CodeDetail update(UUID id, boolean activo, OffsetDateTime vence) {
        PhysicalCode codigo = codigos.findById(id).orElseThrow(() ->
                new ApiException(HttpStatus.NOT_FOUND, "CODE_NOT_FOUND", "Ese código no existe"));
        codigo.setActive(activo);
        codigo.setExpiresAt(vence);
        return CodeDetail.of(codigos.save(codigo));
    }
}
