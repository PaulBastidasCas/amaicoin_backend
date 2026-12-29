/**
 * Pagos y comprobantes. Guardar las capturas de DeUna, validarlas o rechazarlas y atender los reclamos.
 * <p>Rutas: /api/admin/payments, /api/admin/receipt-claims, /api/student/receipts. Canal de la base: los dos.
 * Requisitos: RF-PAG-01, RF-PAG-02, RF-PAG-04.
 * <p>Funciones de la base: fn_receipt_expected, fn_submit_deuna_receipt, fn_receipts_waiting,
 * fn_validate_deuna_payment, fn_reject_deuna_receipt, fn_open_receipt_claim, fn_resolve_receipt_claim. Tablas, vistas y
 * consultas: receipt_claims, vw_admin_pending_verifications, vw_admin_receipt_claims, vw_user_rejected_receipts.
 */
package ec.amaicoin.commerce.payment;
