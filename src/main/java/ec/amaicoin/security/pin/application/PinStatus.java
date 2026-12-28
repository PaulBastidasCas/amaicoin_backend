package ec.amaicoin.security.pin.application;

import java.time.OffsetDateTime;

/** Con {@code confirmedUntil}, hasta esa hora se puede pagar sin volver a escribirlo. */
public record PinStatus(boolean hasPin, boolean locked, OffsetDateTime confirmedUntil) {
}
