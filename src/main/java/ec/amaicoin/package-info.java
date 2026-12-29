/**
 * AmaiCoin: backend del monolito modular.
 * <p>Módulos de negocio: security, commerce, gamification, avatar y economy. Compartidos: config, web, db,
 * domain, mail y files. Tareas programadas: jobs. Vigilancia: monitor.
 * <p>Reglas: api usa application, application usa infrastructure, y nunca al revés. Un módulo no usa los
 * repositorios de otro.
 */
package ec.amaicoin;
