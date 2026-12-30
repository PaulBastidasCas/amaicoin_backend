/**
 * Caja y ventas directas. Abrir y cerrar la caja del turno, y registrar lo que se vende sin la app.
 * <p>Rutas: /api/vendor/cash-sessions, /api/vendor/direct-sales, /api/admin/cash-sessions. Canal de la base:
 * los dos. Requisitos: RF-TUR-02.
 * <p>Funciones de la base: fn_open_cash_session, fn_stock_to_count, fn_close_cash_session, fn_register_direct_sale,
 * fn_void_direct_sale. Tablas, vistas y consultas: cash_sessions, direct_sales, vw_cash_sessions.
 */
package ec.amaicoin.commerce.cash;
