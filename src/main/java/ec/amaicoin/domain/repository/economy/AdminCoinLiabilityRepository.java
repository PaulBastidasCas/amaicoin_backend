package ec.amaicoin.domain.repository.economy;

import ec.amaicoin.domain.view.economy.AdminCoinLiabilityView;
import java.math.BigDecimal;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

public interface AdminCoinLiabilityRepository extends Repository<AdminCoinLiabilityView, BigDecimal> {

    @Query("select v from AdminCoinLiabilityView v")
    AdminCoinLiabilityView read();
}
