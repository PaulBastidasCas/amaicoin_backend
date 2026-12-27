package ec.amaicoin.domain.repository.commerce;

import ec.amaicoin.domain.view.commerce.AdminRealRevenueView;
import ec.amaicoin.domain.view.commerce.RealRevenueRow;
import java.time.LocalDate;
import java.util.List;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

public interface AdminRealRevenueRepository extends Repository<AdminRealRevenueView, LocalDate> {

    @Query("""
            select new ec.amaicoin.domain.view.commerce.RealRevenueRow(
                   v.businessDate, v.cartId, v.cartName, v.locationName, v.paymentMethod,
                   v.totalOrdersDelivered, v.goodsRevenue, v.realRevenue)
              from AdminRealRevenueView v
             where v.businessDate between :firstDay and :lastDay
             order by v.businessDate, v.cartName, v.paymentMethod""")
    List<RealRevenueRow> findBetween(LocalDate firstDay, LocalDate lastDay);
}
