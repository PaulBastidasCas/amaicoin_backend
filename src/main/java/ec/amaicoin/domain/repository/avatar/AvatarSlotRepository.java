package ec.amaicoin.domain.repository.avatar;

import ec.amaicoin.domain.entity.avatar.AvatarSlot;
import ec.amaicoin.domain.repository.ReadOnlyRepository;
import ec.amaicoin.domain.repository.SavingRepository;
import java.util.List;

public interface AvatarSlotRepository extends ReadOnlyRepository<AvatarSlot, String>, SavingRepository<AvatarSlot> {

    /** De atrás hacia adelante. */
    List<AvatarSlot> findAllByOrderBySortOrderAscCodeAsc();
}
