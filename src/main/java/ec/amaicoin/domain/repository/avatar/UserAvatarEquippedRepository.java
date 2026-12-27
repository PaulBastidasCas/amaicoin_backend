package ec.amaicoin.domain.repository.avatar;

import ec.amaicoin.domain.entity.avatar.UserAvatarEquipped;
import ec.amaicoin.domain.repository.ReadOnlyRepository;
import ec.amaicoin.domain.repository.SavingRepository;
import java.util.List;
import java.util.UUID;

public interface UserAvatarEquippedRepository
        extends ReadOnlyRepository<UserAvatarEquipped, UUID>, SavingRepository<UserAvatarEquipped> {

    void delete(UserAvatarEquipped userAvatarEquipped);

    List<UserAvatarEquipped> findByUserId(UUID userId);
}
