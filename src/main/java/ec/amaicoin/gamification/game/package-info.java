/**
 * Juegos y niveles. Listar los juegos, empezar, terminar o abandonar una partida, y revisar partidas y
 * jugadores.
 * <p>Rutas: /api/student/games, /api/admin/games. Canal de la base: los dos. Requisitos: RF-GAM-06, RF-GAM-07,
 * RF-GAM-09, RF-GAM-10.
 * <p>Funciones de la base: fn_get_games, fn_get_game_levels, fn_game_start, fn_game_finish, fn_game_abandon,
 * fn_admin_void_game_session, fn_admin_reset_game_progress. Tablas, vistas y consultas: games, game_levels,
 * game_sessions, user_game_progress, resumen_juegos, partidas_por_revisar y jugadores_por_revisar (consultas).
 */
package ec.amaicoin.gamification.game;
