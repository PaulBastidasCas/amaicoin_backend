package ec.amaicoin.domain.repository.security;

import ec.amaicoin.domain.entity.security.LoginAttempt;
import ec.amaicoin.domain.repository.ReadOnlyRepository;

public interface LoginAttemptRepository extends ReadOnlyRepository<LoginAttempt, Long> {
}
