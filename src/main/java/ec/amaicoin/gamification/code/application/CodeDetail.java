package ec.amaicoin.gamification.code.application;

import ec.amaicoin.domain.entity.gamification.PhysicalCode;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

/** Un código como lo ve el administrador. */
public record CodeDetail(UUID id, String code, UUID productId, int quantity, BigDecimal storeCoin, int maxRedemptions,
        int redemptions, boolean active, OffsetDateTime expiresAt, OffsetDateTime createdAt) {

    static CodeDetail of(PhysicalCode c) {
        return new CodeDetail(c.getId(), c.getCode(), c.getRewardProductId(), c.getRewardQuantity(),
                c.getRewardStoreCoin(), c.getMaxRedemptions(), c.getRedemptionsCount(), c.isActive(), c.getExpiresAt(),
                c.getCreatedAt());
    }
}
