/**
 * Tareas programadas en hora de Ecuador. Solo llaman a la base, por el canal de administración y sin actor.
 * <p>Clases: JobRunner (el canal y el aviso si algo falla), ShiftJobs, ReceiptJobs, RewardJobs, CoinJobs, RankingJobs,
 * PassJobs y PurgeJobs.
 * <p>Tareas: vencer pedidos no retirados y partidas sin terminar (cada 5 minutos, sp_close_finished_shifts); soltar los
 * pedidos por DeUna cuya captura no llegó (cada minuto, sp_expire_receipt_holds); avisar de las capturas por validar con su
 * turno cerca (cada 5 minutos, fn_receipts_waiting);
 * vencer premios físicos (diario, 00:10, sp_expire_rewards); vencer tiendacoin sin actividad (diario, 00:20,
 * sp_expire_inactive_coins); cerrar los rankings que ya terminaron, cada noche por si un cierre falló (sp_close_ranking):
 * el semanal de compras (diario, 00:05), el concurso de avatares del mes (diario, 00:10) y el semanal de cada juego (diario,
 * 00:30); programar la siguiente temporada del pase (diario, 00:40, sp_roll_pass_season); purgar
 * intentos, enlaces y sesiones viejos (diario, 03:00, fn_purge_security_data); borrar los datos de las cuentas sin
 * confirmar (diario, 03:15, fn_purge_unverified_accounts); borrar capturas de deuna (diario, 03:30,
 * fn_receipts_to_purge y fn_mark_receipts_purged).
 */
package ec.amaicoin.jobs;
