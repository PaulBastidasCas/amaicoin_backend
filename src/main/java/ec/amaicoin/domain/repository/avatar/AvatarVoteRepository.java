package ec.amaicoin.domain.repository.avatar;

import ec.amaicoin.domain.entity.avatar.AvatarVote;
import ec.amaicoin.domain.repository.ReadOnlyRepository;
import ec.amaicoin.domain.repository.SavingRepository;
import java.util.UUID;

public interface AvatarVoteRepository extends ReadOnlyRepository<AvatarVote, UUID>, SavingRepository<AvatarVote> {
}
