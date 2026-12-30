package ec.amaicoin.gamification.game.application;

import ec.amaicoin.db.api.gamification.GameSessionRow;
import ec.amaicoin.domain.enums.GameDifficulty;
import ec.amaicoin.domain.enums.GameSessionStatus;
import java.math.BigDecimal;
import java.util.UUID;

/**
 * Cómo terminó una partida, según la base. {@code won} puede ser falso aunque la PWA diga que ganó, si el puntaje no es
 * creíble. {@code unlockedLevel} y {@code bonusProductId} vienen solo si los consiguió con esta partida.
 */
public record GameResult(UUID id, GameSessionStatus status, Boolean won, Integer score, Integer heartsLeft,
        BigDecimal storeCoin, GameDifficulty unlockedLevel, UUID bonusProductId) {

    static GameResult of(GameSessionRow p) {
        return new GameResult(p.id(), p.status(), p.won(), p.score(), p.heartsLeft(), p.rewardStoreCoin(),
                p.unlockedLevel(), p.bonusProductId());
    }
}
