package com.jannetai.backend.society.billing.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/** Requests and responses for bills, payments, expenses and the ledger. Amounts are whole rupees. */
public final class BillingDtos {

    private BillingDtos() {
    }

    /** penaltyKind: NONE, FIXED (penaltyAmount rupees a month) or PERCENT (penaltyPercent of the bill a month). */
    public record BillingSettings(
            @NotNull Boolean autoCreate,
            @NotNull @Min(1) @Max(28) Integer createDay,
            @NotNull @Min(1) @Max(28) Integer payByDay,
            @NotNull @Min(0) @Max(1_000_000) Integer unitAmount,
            @NotNull @Pattern(regexp = "NONE|FIXED|PERCENT", message = "must be NONE, FIXED or PERCENT") String penaltyKind,
            @NotNull @Min(0) @Max(1_000_000) Integer penaltyAmount,
            @NotNull @DecimalMin("0") @DecimalMax("5") @Digits(integer = 1, fraction = 2) BigDecimal penaltyPercent,
            @NotNull @Min(0) @Max(60) Integer graceDays,
            String upiId) {
    }

    /** period: 2026-12. */
    public record PeriodRequest(@NotNull String period) {
    }

    /** dueOn: last day to pay without being late; the society's usual day when missing. */
    public record SendRequest(@NotNull String period, LocalDate dueOn) {
    }

    /** everyMonth: this unit pays this amount in the coming months too. */
    public record AmountRequest(@NotNull @Min(1) @Max(1_000_000) Integer amount, boolean everyMonth) {
    }

    public record ReasonRequest(String reason) {
    }

    /** A resident paid with UPI. paidOn: today when missing. */
    public record PayRequest(String utr, LocalDate paidOn) {
    }

    /** The Society Admin enters money that arrived: UPI (reference = UTR number), CASH, CHEQUE or BANK. */
    public record RecordPaymentRequest(
            @NotNull @Pattern(regexp = "UPI|CASH|CHEQUE|BANK", message = "must be UPI, CASH, CHEQUE or BANK") String method,
            String reference, LocalDate paidOn) {
    }

    /**
     * status: DRAFT, DUE, CHECK (a payment waits for the Society Admin), PAID or CANCELLED. penalty and total are
     * today's for a DUE bill and the ones that were paid otherwise. reference: only for the Society Admin and the
     * person who entered it.
     */
    public record BillResponse(String billId, String period, String unitLabel, int amount, int penalty, int total,
                               String status, boolean late, LocalDate dueOn, String penaltyRemovedWhy,
                               String cancelReason, String paymentId, String method, String reference,
                               LocalDate paidOn, String receiptNo, String refuseReason, LocalDateTime remindedAt) {
    }

    /** upiLink opens a UPI app with the amount filled in; both are missing while the society has no UPI ID.
     *  mayPay: false when the owner or the tenant did not allow this person to pay. */
    public record MyBillResponse(BillResponse bill, boolean mayPay, String upiId, String upiLink) {
    }

    /** One month for the Society Admin. stillDue is without penalties. suggestedDueOn: for sending the drafts. */
    public record MonthResponse(String period, int drafts, long billed, int billedCount, long received,
                                int receivedCount, long stillDue, int stillDueCount, LocalDate suggestedDueOn,
                                List<BillResponse> bills) {
    }

    public record PendingPaymentResponse(BillResponse bill, String enteredByName, LocalDateTime enteredAt) {
    }

    public record CountResponse(int count) {
    }

    public record ExpenseResponse(String expenseId, String title, int amount, LocalDate spentOn, boolean billAdded) {
    }

    /**
     * What every resident may see: totals and expenses, never which unit has not paid. payments: confirmed payments
     * of the month, also for bills of other months. billsPaid of billsSent: bills of this month.
     */
    public record LedgerResponse(String period, long moneyIn, int payments, int billsPaid, int billsSent,
                                 long moneyOut, long left, List<ExpenseResponse> expenses) {
    }

    /** A PDF or photo to open in the browser; works for a few minutes. */
    public record LinkResponse(String url) {
    }
}
