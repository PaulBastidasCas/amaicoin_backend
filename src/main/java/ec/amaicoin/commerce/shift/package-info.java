/**
 * Lugares, turnos y plazos. Administrar escuelas, carritos, vendedores, franjas y días sin atención, y ampliar
 * el plazo de un pedido pagado.
 * <p>Rutas: /api/public/locations, /api/admin/locations, /api/admin/carts, /api/admin/schedules, /api/admin/days-off
 * y /api/admin/unclaimed-orders. Canal de la base: los dos.
 * Requisitos: RF-OPE-01, RF-TUR-01.
 * <p>Funciones de la base: fn_admin_extend_pickup. Tablas, vistas y consultas: locations, carts, cart_staff,
 * schedules, service_exceptions, vw_admin_unclaimed_orders.
 */
package ec.amaicoin.commerce.shift;
