package ec.amaicoin.domain.repository.avatar;

import ec.amaicoin.domain.entity.avatar.UserAvatarItem;
import ec.amaicoin.domain.repository.ReadOnlyRepository;
import java.util.UUID;

public interface UserAvatarItemRepository extends ReadOnlyRepository<UserAvatarItem, UUID> {

    boolean existsByUserIdAndProductId(UUID userId, UUID productId);
}
