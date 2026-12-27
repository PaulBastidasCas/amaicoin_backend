/**
 * Pase AmaiCoin. La temporada en curso con su nivel, sus misiones y sus premios, y el editor de temporadas.
 * <p>Rutas: /api/student/pass, /api/admin/pass-seasons. Canal de la base: los dos. Requisitos: RF-MON-09, RF-
 * PAS-01.
 * <p>Funciones de la base: fn_get_pass, fn_get_pass_missions, fn_get_pass_rewards,
 * fn_admin_create_pass_season, fn_admin_schedule_pass_season, fn_admin_grant_pass. Tablas, vistas y consultas:
 * pass_seasons, pass_levels, pass_missions, pass_rewards, user_pass_progress, user_pass_missions,
 * user_pass_rewards, avance_pase (consulta).
 */
package ec.amaicoin.economy.pass;
