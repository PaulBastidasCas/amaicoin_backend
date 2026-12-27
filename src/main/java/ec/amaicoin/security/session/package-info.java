/**
 * Sesiones y JWT. Abrir la sesión, renovarla con el refresh token rotativo, detectar un token robado, listar
 * los dispositivos y cerrarlos.
 * <p>Rutas: /api/auth/refresh, /api/auth/logout, /api/account/sessions. Canal de la base: administración.
 * Requisitos: RF-AUT-04.
 * <p>Funciones de la base: fn_session_lookup. Tablas, vistas y consultas: user_sessions.
 */
package ec.amaicoin.security.session;
