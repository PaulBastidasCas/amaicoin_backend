/**
 * Pedidos. Crear la pre-orden, también como invitado, enviar la captura de la que se paga con DeUna, cambiarla, anularla y
 * consultar su QR y su estado.
 * <p>Rutas: /api/student/orders, /api/guest/orders. Canal de la base: común. Requisitos: RF-PED-01, RF-PED-02.
 * <p>Funciones de la base: fn_create_order, fn_add_order_item, fn_remove_order_item, fn_cancel_order,
 * fn_order_detail, fn_guest_order. Tablas, vistas y consultas: orders, order_items, order_status_history.
 */
package ec.amaicoin.commerce.order;
