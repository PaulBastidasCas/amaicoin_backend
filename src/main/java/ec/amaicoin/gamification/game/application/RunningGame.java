package ec.amaicoin.gamification.game.application;

import ec.amaicoin.db.api.gamification.GameSessionRow;
import ec.amaicoin.domain.entity.gamification.GameSession;
import ec.amaicoin.domain.enums.GameDifficulty;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

/** Una partida en curso, con las reglas que tenía al empezar. Después de {@code expiresAt} cuenta como perdida. */
public record RunningGame(UUID id, String gameCode, GameDifficulty level, int hearts, int roundSeconds, int minSeconds,
        int goalScore, BigDecimal rewardTc, OffsetDateTime startedAt, OffsetDateTime expiresAt) {

    static RunningGame of(GameSessionRow p) {
        return new RunningGame(p.id(), p.gameCode(), p.level(), p.roundHearts(), p.roundSeconds(), p.minSeconds(),
                p.goalScore(), p.rewardTc(), p.startedAt(), p.expiresAt());
    }

    static RunningGame of(GameSession p) {
        return new RunningGame(p.getId(), p.getGameCode(), p.getLevel(), p.getRoundHearts(), p.getRoundSeconds(),
                p.getMinSeconds(), p.getGoalScore(), p.getRewardTc(), p.getStartedAt(), p.getExpiresAt());
    }
}
