package ec.amaicoin.db.api.commerce;

import ec.amaicoin.domain.enums.CancelReason;
import ec.amaicoin.domain.enums.OrderStatus;
import ec.amaicoin.domain.enums.ReceiptClaimStatus;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;

/**
 * Lo que ve un invitado de su pedido. Resultado de {@code fn_guest_order}. {@code receiptDueAt}: hasta cuándo se aparta mientras
 * envía su captura; vacío si ya la envió o venció. {@code receiptRetryUntil}: hasta cuándo puede cambiarla, una sola vez.
 */
public record GuestOrderRow(String orderCode, OrderStatus status, CancelReason cancelReason, BigDecimal totalAmount,
        String pickupCode, LocalDate serviceDate, String slotName, LocalTime startTime, LocalTime endTime,
        String locationName, String cartName, OffsetDateTime pickupUntil, OffsetDateTime refundedAt,
        String itemsSummary, OffsetDateTime claimUntil, ReceiptClaimStatus claimStatus, String claimAnswer,
        OffsetDateTime receiptDueAt, boolean receiptSent, OffsetDateTime receiptRetryUntil) {
}
