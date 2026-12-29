package ec.amaicoin.mail.event;

/**
 * Cambió la cuenta que recibe los pagos. Se publica uno por administrador, en la transacción que hizo el cambio.
 *
 * @param changed qué cambió, como «el celular»
 */
public record PaymentAccountMail(String to, String fullName, String changedBy, String changed, String newValue) {

    /** Sin el destinatario, por si termina en un registro. */
    @Override
    public String toString() {
        return "PaymentAccountMail[changed=" + changed + "]";
    }
}
