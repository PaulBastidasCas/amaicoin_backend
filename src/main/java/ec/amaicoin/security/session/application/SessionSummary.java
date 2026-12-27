package ec.amaicoin.security.session.application;

import java.time.OffsetDateTime;

/** Una sesión abierta, como la ve su dueño. */
public record SessionSummary(String device, String ip, OffsetDateTime startedAt, OffsetDateTime lastUsedAt,
        boolean current) {
}
