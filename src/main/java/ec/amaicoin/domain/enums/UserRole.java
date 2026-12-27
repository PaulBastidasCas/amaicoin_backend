package ec.amaicoin.domain.enums;

/** Rol de una cuenta. Tipo {@code user_role_enum} de la base. */
public enum UserRole {
    /** Cliente registrado: pide, juega y usa monedas. */
    STUDENT,
    /** Vendedor: cobra y despacha en los carritos que tiene asignados. */
    VENDOR,
    /** Administrador: catálogo, pagos y auditoría. */
    ADMIN
}
