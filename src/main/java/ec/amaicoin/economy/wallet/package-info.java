/**
 * Billetera de TiendaCoin. Saldo, vencimiento e historial del estudiante, y ajustes del Administrador.
 * <p>Rutas: /api/student/wallet, /api/admin/coin-adjustments. Canal de la base: los dos. Requisitos: RF-
 * MON-01, RF-MON-05.
 * <p>Funciones de la base: fn_coin_admin_adjust. Tablas, vistas y consultas: coin_balances, coin_ledger,
 * vw_user_wallet, vw_user_coin_history.
 */
package ec.amaicoin.economy.wallet;
