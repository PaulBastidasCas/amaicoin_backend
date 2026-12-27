/**
 * Ingreso y registro. Entrar con Google o con correo y contraseña, registrarse, confirmar el correo,
 * desbloquear la contraseña y restablecerla.
 * <p>Rutas: /api/auth/&#42;&#42;. Canal de la base: administración. Requisitos: RF-AUT-01, RF-AUT-03.
 * <p>Funciones de la base: fn_auth_google_login, fn_auth_register_local, fn_auth_verify_email,
 * fn_auth_password_login_material, fn_auth_register_login_failure, fn_auth_register_login_success,
 * fn_auth_request_link, fn_auth_unlock_account, fn_auth_reset_password. Tablas, vistas y consultas:
 * login_attempts.
 */
package ec.amaicoin.security.auth;
