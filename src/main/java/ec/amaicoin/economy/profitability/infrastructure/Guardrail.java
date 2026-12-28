package ec.amaicoin.economy.profitability.infrastructure;

/** Una regla que mantiene sana la economía. {@code currentValue} explica cómo está hoy. */
public record Guardrail(int number, String rule, String currentValue, Status status) {

    public enum Status {
        OK,
        /** Conviene mirarla pronto. */
        REVIEW,
        /** Se está incumpliendo. */
        ALERT,
        /** Todavía no hay ventas con las que calcularla. */
        NO_DATA
    }
}
