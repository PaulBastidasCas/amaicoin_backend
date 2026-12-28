/**
 * PIN de la billetera. Definir, confirmar, cambiar y recuperar el PIN que protege los pagos de más de 5 TC.
 * <p>Rutas: /api/account/pin/&#42;&#42; y /api/auth/reset-pin. Canal de la base: administración. Requisitos: RF-AUT-05.
 * <p>Funciones de la base: fn_auth_set_pin, fn_auth_pin_material, fn_auth_register_pin_success,
 * fn_auth_register_pin_failure, fn_auth_reset_pin, fn_wallet_security_status. Tablas, vistas y consultas:
 * user_credentials (sin entidad).
 */
package ec.amaicoin.security.pin;
