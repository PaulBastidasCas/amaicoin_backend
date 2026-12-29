package ec.amaicoin.security.pin.application;

import java.time.OffsetDateTime;

/**
 * Con {@code confirmedUntil}, hasta esa hora se puede pagar sin volver a escribirlo, solo en esta sesión. {@code recentLogin}: esta
 * sesión ingresó hace poco. Ante un AP018, la PWA pide lo que falte: volver a ingresar, crear el PIN o confirmarlo.
 */
public record PinStatus(boolean hasPin, boolean locked, OffsetDateTime confirmedUntil, boolean recentLogin) {
}
