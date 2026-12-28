package ec.amaicoin.gamification.reward.infrastructure;

import ec.amaicoin.domain.enums.RewardSource;
import ec.amaicoin.domain.enums.RewardStatus;
import java.time.OffsetDateTime;
import java.util.UUID;

/** Un premio físico. Para retirarlo, su {@code id} va en un pedido como {@code rewardId}. */
public record PhysicalReward(UUID id, UUID productId, String productName, String imageUrl, RewardSource source,
        RewardStatus status, OffsetDateTime createdAt, OffsetDateTime expiresAt, OffsetDateTime claimedAt) {
}
