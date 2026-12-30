package ec.amaicoin.gamification.game.application;

import com.fasterxml.jackson.annotation.JsonRawValue;
import ec.amaicoin.db.api.gamification.GameLevelRow;
import ec.amaicoin.db.api.gamification.GameRow;
import ec.amaicoin.domain.enums.GameDifficulty;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Un juego encendido, con sus niveles y lo que el estudiante tiene en él. {@code hearts} son todos los corazones que puede
 * usar ahora; {@code extraHearts}, los que no vencen. {@code needsPurchase}: todavía no puede empezar, porque le falta
 * retirar una compra pagada en efectivo o por transferencia; vale igual para todos los juegos. {@code coinsLeftToday}: el
 * TiendaCoin que todavía puede ganar hoy, entre todos los juegos, según lo que compró en los últimos días. Con 0 juega y compite,
 * pero no gana monedas: la PWA lo dice antes de empezar.
 */
public record GameInfo(String code, String name, String description, String imageUrl, boolean needsPurchase,
        int dailyHearts, Integer hearts, Integer extraHearts, OffsetDateTime heartsResetAt,
        GameDifficulty unlockedLevel, Integer winStreak,
        int winsToLevelUp, OffsetDateTime levelResetsAt, Integer sessionsLeftToday, BigDecimal coinsLeftToday,
        Integer bestScore,
        Integer weekBestScore, Integer weekPosition, int rankingTopN, String rankingPrizeName,
        Integer rankingRewardQuantity, BigDecimal rankingRewardTc, List<LevelInfo> levels) {

    /** {@code difficulty} son los ajustes que lee la PWA. {@code bonusAvailable}: si el estudiante todavía puede ganarlo. */
    public record LevelInfo(GameDifficulty level, boolean unlocked, int roundSeconds, int roundHearts, int goalScore,
            BigDecimal rewardTc, int winsToLevelUp, UUID bonusProductId, String bonusName, String bonusImageUrl,
            String bonusAssetKey, Integer bonusQuantity, boolean bonusAvailable, @JsonRawValue String difficulty) {

        private static LevelInfo of(GameLevelRow n) {
            return new LevelInfo(n.level(), n.isUnlocked(), n.roundSeconds(), n.roundHearts(), n.goalScore(),
                    n.rewardTc(), n.winsToLevelUp(), n.bonusProductId(), n.bonusName(), n.bonusImageUrl(),
                    n.bonusAssetKey(), n.bonusQuantity(), n.bonusAvailable(), n.difficulty());
        }
    }

    static GameInfo of(GameRow j, boolean needsPurchase, List<GameLevelRow> niveles) {
        return new GameInfo(j.gameCode(), j.gameName(), j.description(), j.imageUrl(), needsPurchase, j.dailyHearts(),
                j.hearts(), j.extraHearts(), j.heartsResetAt(), j.unlockedLevel(), j.winStreak(), j.winsToLevelUp(),
                j.levelResetsAt(), j.sessionsLeftToday(), j.coinsLeftToday(), j.bestScore(), j.weekBestScore(), j.weekPosition(),
                j.rankingTopN(), j.rankingPrizeName(), j.rankingRewardQuantity(), j.rankingRewardTc(),
                niveles.stream().filter(nivel -> nivel.gameCode().equals(j.gameCode())).map(LevelInfo::of).toList());
    }
}
