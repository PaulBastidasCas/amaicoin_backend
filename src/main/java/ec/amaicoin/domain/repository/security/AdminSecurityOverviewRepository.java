package ec.amaicoin.domain.repository.security;

import ec.amaicoin.domain.repository.ReadOnlyRepository;
import ec.amaicoin.domain.view.security.AdminSecurityOverviewView;
import java.util.UUID;

public interface AdminSecurityOverviewRepository extends ReadOnlyRepository<AdminSecurityOverviewView, UUID> {
}
