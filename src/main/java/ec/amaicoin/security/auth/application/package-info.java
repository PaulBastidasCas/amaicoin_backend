/**
 * Servicios de «Ingreso y registro», con sus transacciones.
 * <p>AuthService (Google y contraseña con Argon2id), RegistrationService (registro sin contraseña y enlaces),
 * PasswordPolicy y LinkMailer.
 * Si el ingreso falla, registra el fallo en la base sin lanzar una excepción que lo deshaga.
 */
package ec.amaicoin.security.auth.application;
