package ec.amaicoin.commerce.order.application;

import ec.amaicoin.db.api.GuestOrderRow;

/** El pedido de un invitado. Quien tenga el {@code qrToken} lo consulta y lo retira: la PWA debe guardarlo. */
public record GuestOrder(String qrToken, GuestOrderRow order) {
}
