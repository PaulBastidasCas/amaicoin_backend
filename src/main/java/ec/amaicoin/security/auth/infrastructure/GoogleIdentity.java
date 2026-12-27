package ec.amaicoin.security.auth.infrastructure;

/** Lo que Google asegura de quien ingresa. {@code hostedDomain} solo viene en las cuentas de Google Workspace. */
public record GoogleIdentity(String sub, String email, boolean emailVerified, String name, String hostedDomain) {
}
