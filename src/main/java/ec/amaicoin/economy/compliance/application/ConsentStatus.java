package ec.amaicoin.economy.compliance.application;

import java.time.OffsetDateTime;

/** Un documento vigente y si el usuario lo aceptó. Una versión nueva se acepta otra vez. */
public record ConsentStatus(String code, int version, String title, String url, OffsetDateTime acceptedAt) {
}
