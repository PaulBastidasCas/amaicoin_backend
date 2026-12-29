package ec.amaicoin.mail.event;

/**
 * Alguien más es administrador. Se publica uno por cada administrador que ya había, en la transacción que hizo el cambio.
 *
 * @param addedBy quién lo hizo
 * @param newName el nombre del administrador nuevo
 */
public record NewAdminMail(String to, String fullName, String addedBy, String newName, String newEmail) {

    /** Sin correos ni nombres, por si termina en un registro. */
    @Override
    public String toString() {
        return "NewAdminMail[***]";
    }
}
