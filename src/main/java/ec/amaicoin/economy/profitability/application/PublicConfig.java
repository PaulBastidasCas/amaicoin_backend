package ec.amaicoin.economy.profitability.application;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/**
 * Lo que la PWA necesita saber antes de pedir o de ingresar. Nada es secreto y todo lo cambia el administrador en los
 * parámetros. {@code deuna} no viene si faltan el celular y el QR: entonces la PWA no ofrece ese medio de pago.
 * {@code pinThresholdTc}: cuánto TiendaCoin se gasta en 24 horas sin confirmar el PIN; no viene si nunca se pide.
 * {@code guestOrders}: si se puede pedir sin cuenta.
 */
public record PublicConfig(DeUnaAccount deuna, Limits limits, CashPolicy cashPolicy, String coinName,
        BigDecimal coinUsdValue, BigDecimal pinThresholdTc, boolean guestOrders, boolean passwordLogin,
        int passwordMinLength) {

    /** A dónde transferir. Puede faltar el celular o el QR, no los dos. */
    public record DeUnaAccount(String accountName, String phone, String qrImageUrl) {
    }

    /**
     * {@code studentUnits}: unidades que un estudiante tiene apartadas sin pago validado, entre todos sus pedidos;
     * {@code newAccountUnits}, lo mismo hasta que retire su primera compra. {@code guestUnits}, las de un pedido de
     * invitado. Después, los pedidos abiertos a la vez, con cuántos días de anticipación se pide (0: solo para el mismo día),
     * desde cuántos minutos antes de que empiece un turno y cuántos se aparta uno por DeUna mientras llega su captura.
     */
    public record Limits(int studentUnits, int newAccountUnits, int guestUnits, int openOrders, int openCashOrders,
            int preorderDays, int orderWindowMinutes, int deunaHoldMinutes) {
    }

    /**
     * Qué pasa con los pedidos en efectivo o con TiendaCoin que no se retiran: con {@code missedToSuspend} en los últimos
     * {@code windowDays} días, {@code suspensionDays} sin pagar en efectivo; con {@code missedToBlock}, la cuenta se bloquea.
     */
    public record CashPolicy(int missedToSuspend, int suspensionDays, int missedToBlock, int windowDays) {
    }

    static final List<String> PARAMETROS = List.of("deuna_account_name", "deuna_phone", "deuna_qr_url",
            "student_max_units", "new_account_max_units", "guest_max_units", "max_open_orders_per_user",
            "max_open_cash_orders", "max_preorder_days", "order_window_minutes", "deuna_hold_minutes",
            "abandon_cash_threshold", "cash_suspension_days", "abandon_block_threshold", "abandon_lookback_days",
            "store_coin_name", "store_coin_usd_value", "wallet_pin_required", "wallet_pin_threshold_tc",
            "guest_orders_enabled", "local_login_enabled", "password_min_length");

    /** @param p el valor de cada uno de los {@link #PARAMETROS} */
    static PublicConfig of(Map<String, String> p) {
        return new PublicConfig(cuenta(p),
                new Limits(entero(p, "student_max_units"),
                        Math.min(entero(p, "student_max_units"), entero(p, "new_account_max_units")), entero(p, "guest_max_units"),
                        entero(p, "max_open_orders_per_user"), entero(p, "max_open_cash_orders"),
                        entero(p, "max_preorder_days"), entero(p, "order_window_minutes"),
                        entero(p, "deuna_hold_minutes")),
                new CashPolicy(entero(p, "abandon_cash_threshold"), entero(p, "cash_suspension_days"),
                        entero(p, "abandon_block_threshold"), entero(p, "abandon_lookback_days")),
                p.get("store_coin_name"), new BigDecimal(p.get("store_coin_usd_value")),
                Boolean.parseBoolean(p.get("wallet_pin_required")) ? new BigDecimal(p.get("wallet_pin_threshold_tc")) : null,
                Boolean.parseBoolean(p.get("guest_orders_enabled")), Boolean.parseBoolean(p.get("local_login_enabled")),
                entero(p, "password_min_length"));
    }

    private static DeUnaAccount cuenta(Map<String, String> p) {
        String celular = textoONada(p.get("deuna_phone"));
        String qr = textoONada(p.get("deuna_qr_url"));
        return celular == null && qr == null ? null
                : new DeUnaAccount(textoONada(p.get("deuna_account_name")), celular, qr);
    }

    private static int entero(Map<String, String> p, String clave) {
        return Integer.parseInt(p.get(clave));
    }

    private static String textoONada(String texto) {
        return texto.isBlank() ? null : texto;
    }
}
