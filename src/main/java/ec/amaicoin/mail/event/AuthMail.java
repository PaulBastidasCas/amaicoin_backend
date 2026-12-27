package ec.amaicoin.mail.event;

import ec.amaicoin.domain.enums.AuthTokenPurpose;

/** Hay un enlace por enviar. Se publica en la misma transacción que emitió el token. */
public record AuthMail(AuthTokenPurpose purpose, String to, String fullName, String token, int minutes) {

    /** Sin el token ni el destinatario, por si termina en un registro. */
    @Override
    public String toString() {
        return "AuthMail[purpose=" + purpose + "]";
    }
}
