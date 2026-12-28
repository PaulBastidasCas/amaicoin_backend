/**
 * Reglamento y pausa. Aceptar el reglamento, la política y la casilla del registro, publicarlos, y pausar los
 * juegos.
 * <p>Rutas: /api/student/consents, /api/student/pause, /api/public/documents, /api/admin/documents y
 * /api/admin/users/{id}/pause. Canal de la base: los dos. Requisitos: RF-LEG-01.
 * <p>Funciones de la base: fn_accept_legal_document, fn_pause_gamification, fn_publish_legal_document. Tablas,
 * vistas y consultas: legal_documents, user_consents.
 */
package ec.amaicoin.economy.compliance;
