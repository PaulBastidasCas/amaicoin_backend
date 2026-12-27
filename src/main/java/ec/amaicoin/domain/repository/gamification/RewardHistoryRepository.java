package ec.amaicoin.domain.repository.gamification;

import ec.amaicoin.domain.view.gamification.RewardHistoryRow;
import ec.amaicoin.domain.view.gamification.RewardHistoryView;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

public interface RewardHistoryRepository extends Repository<RewardHistoryView, OffsetDateTime> {

    @Query("""
            select new ec.amaicoin.domain.view.gamification.RewardHistoryRow(
                   v.userId, v.source, v.reward, v.quantity, v.createdAt)
              from RewardHistoryView v
             where v.userId = :userId
             order by v.createdAt desc""")
    Slice<RewardHistoryRow> findByUser(UUID userId, Pageable page);
}
