package ec.amaicoin.domain.enums;

/** Clase de un registro de la bitácora. Tipo {@code audit_category_enum} de la base. */
public enum AuditCategory {
    /** Cambio de un dato administrativo (precio, rol, premio, horario...). */
    DATA,
    /** Evento de seguridad (bloqueo, reutilización de token, sesión revocada...). */
    SECURITY
}
