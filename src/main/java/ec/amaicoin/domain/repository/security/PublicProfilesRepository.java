package ec.amaicoin.domain.repository.security;

import ec.amaicoin.domain.repository.ReadOnlyRepository;
import ec.amaicoin.domain.view.security.PublicProfilesView;
import java.util.UUID;

public interface PublicProfilesRepository extends ReadOnlyRepository<PublicProfilesView, UUID> {
}
