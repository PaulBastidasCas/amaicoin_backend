package ec.amaicoin.domain.repository.security;

import ec.amaicoin.domain.repository.ReadOnlyRepository;
import ec.amaicoin.domain.view.security.AdminSecurityOverviewView;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;

public interface AdminSecurityOverviewRepository extends ReadOnlyRepository<AdminSecurityOverviewView, UUID> {

    /** Primero las bloqueadas y después las que más han fallado hoy. */
    Slice<AdminSecurityOverviewView> findAllByOrderByPasswordLockedDescPinLockedDescFailures24hDescUserIdAsc(
            Pageable page);
}
