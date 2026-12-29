package ec.amaicoin.economy.promotion.application;

import ec.amaicoin.domain.entity.economy.Promotion;
import java.time.OffsetDateTime;
import java.util.UUID;

/** Una promoción como la ve el administrador, vigente o no. */
public record PromotionSummary(UUID id, String code, String name, String description, String imageUrl,
        OffsetDateTime startsAt, OffsetDateTime endsAt, boolean membersOnly, boolean active, long version) {

    static PromotionSummary of(Promotion p) {
        return new PromotionSummary(p.getId(), p.getCode(), p.getName(), p.getDescription(), p.getImageUrl(),
                p.getStartsAt(), p.getEndsAt(), p.isMembersOnly(), p.isActive(), p.getVersion());
    }
}
