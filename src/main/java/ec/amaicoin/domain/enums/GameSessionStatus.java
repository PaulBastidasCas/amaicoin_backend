package ec.amaicoin.domain.enums;

/** En qué va una partida. Tipo {@code game_session_status_enum} de la base. */
public enum GameSessionStatus {
    /** En curso. */
    STARTED,
    /** Terminó con un puntaje. */
    FINISHED,
    /** El estudiante salió: sin puntaje ni premio, y puede empezar otra. */
    ABANDONED,
    /** Superó la duración máxima. */
    EXPIRED
}
