package ec.amaicoin.domain.repository.avatar;

import ec.amaicoin.domain.entity.avatar.AvatarSlot;
import ec.amaicoin.domain.repository.ReadOnlyRepository;
import ec.amaicoin.domain.repository.SavingRepository;

public interface AvatarSlotRepository extends ReadOnlyRepository<AvatarSlot, String>, SavingRepository<AvatarSlot> {
}
