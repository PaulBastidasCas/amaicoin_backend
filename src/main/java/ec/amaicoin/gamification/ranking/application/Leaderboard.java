package ec.amaicoin.gamification.ranking.application;

import ec.amaicoin.domain.enums.GameDifficulty;
import java.util.List;

/** Un ranking en vivo: los primeros y el puesto de quien pregunta, si ya participó. */
public record Leaderboard(List<Entry> top, ScorePosition mine) {

    /** Solo el nombre público. {@code level} viene en los rankings de los juegos. */
    public record Entry(int position, String publicName, int score, GameDifficulty level, boolean me) {
    }

    public record ScorePosition(int position, int score) {
    }
}
