package ec.amaicoin.gamification.game.application;

import com.fasterxml.jackson.annotation.JsonRawValue;
import ec.amaicoin.domain.entity.gamification.Game;
import ec.amaicoin.domain.entity.gamification.GameLevel;
import ec.amaicoin.domain.enums.GameDifficulty;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/** Un juego como lo ve el administrador, encendido o no, con todas sus reglas. */
public record GameDetail(String code, String name, String description, String imageUrl, int sortOrder, boolean active,
        int dailyHearts, Integer maxSessionsPerDay, int rankingTopN, UUID rankingRewardProductId,
        int rankingRewardQuantity, BigDecimal rankingRewardTc, long version, List<LevelDetail> levels) {

    public record LevelDetail(GameDifficulty level, int roundSeconds, int roundHearts, int minSeconds, int goalScore,
            int maxScore, int maxScorePerSecond, BigDecimal rewardTc, int winsToLevelUp, UUID bonusProductId,
            int bonusQuantity, int bonusMaxPerWeek, @JsonRawValue String difficulty, long version) {

        private static LevelDetail of(GameLevel n) {
            return new LevelDetail(n.getLevel(), n.getRoundSeconds(), n.getRoundHearts(), n.getMinSeconds(),
                    n.getGoalScore(), n.getMaxScore(), n.getMaxScorePerSecond(), n.getRewardTc(),
                    n.getWinsToLevelUp(), n.getBonusProductId(), n.getBonusQuantity(), n.getBonusMaxPerWeek(),
                    n.getDifficulty(), n.getVersion());
        }
    }

    static GameDetail of(Game j, List<GameLevel> niveles) {
        return new GameDetail(j.getCode(), j.getName(), j.getDescription(), j.getImageUrl(), j.getSortOrder(),
                j.isActive(), j.getDailyHearts(), j.getMaxSessionsPerDay(), j.getRankingTopN(),
                j.getRankingRewardProductId(), j.getRankingRewardQuantity(), j.getRankingRewardTc(), j.getVersion(),
                niveles.stream().map(LevelDetail::of).toList());
    }
}
