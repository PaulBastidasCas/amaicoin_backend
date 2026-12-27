package ec.amaicoin.domain.enums;

/** Para qué sirve un enlace enviado por correo. Tipo {@code auth_token_purpose_enum} de la base. */
public enum AuthTokenPurpose {
    /** Confirmar el correo de una cuenta con contraseña. */
    EMAIL_VERIFY,
    /** Desbloquear la contraseña tras los intentos fallidos. */
    ACCOUNT_UNLOCK,
    /** Restablecer la contraseña olvidada. */
    PASSWORD_RESET,
    /** Definir un PIN nuevo: lo olvidó o lo bloqueó por intentos fallidos. */
    PIN_RESET
}
