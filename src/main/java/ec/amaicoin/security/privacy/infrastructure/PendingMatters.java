package ec.amaicoin.security.privacy.infrastructure;

import java.math.BigDecimal;

/**
 * Lo que tiene pendiente una cuenta antes de eliminar sus datos. {@code deunaOrders} y {@code openClaims} hay que
 * resolverlos primero. {@code openOrders}, en efectivo o TiendaCoin, se anulan solos, y {@code rewardsToExpire} se pierden.
 * Si {@code storeCoinBalance} no es cero, hay que explicar cómo se liquidó.
 */
public record PendingMatters(long deunaOrders, long openClaims, long openOrders, long rewardsToExpire,
        BigDecimal storeCoinBalance) {
}
