/**
 * Despacho. El panel del vendedor: pedidos por retirar, búsqueda por QR, código o cédula, y entrega. El administrador, además, los anula.
 * <p>Rutas: /api/vendor/orders, /api/admin/orders. Canal de la base: los dos. Requisitos: RF-DSP-01, RF-PED-03.
 * <p>Funciones de la base: fn_vendor_find_orders, fn_dispatch_order, fn_cancel_order. Tablas, vistas y
 * consultas: vw_vendor_active_orders.
 */
package ec.amaicoin.commerce.dispatch;
