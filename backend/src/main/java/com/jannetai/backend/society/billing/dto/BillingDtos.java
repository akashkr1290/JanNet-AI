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

    /** The Society Admin enters money that arrived: UPI (reference = UTR number), CASH, CHEQUE or BANK.
     *  amount: less than what is due = a part payment, missing = everything that is due. */
    public record RecordPaymentRequest(
            @NotNull @Pattern(regexp = "UPI|CASH|CHEQUE|BANK", message = "must be UPI, CASH, CHEQUE or BANK") String method,
            String reference, LocalDate paidOn, Integer amount) {
    }

    /** An extra charge. unitIds: these flats, missing = every flat. dueOn: ten days from today when missing. */
    public record ExtraChargeRequest(String title, @NotNull @Min(1) @Max(1_000_000) Integer amount, LocalDate dueOn,
                                     List<String> unitIds) {
    }

    /**
     * status: DRAFT, DUE, CHECK (a payment waits for the Society Admin), PAID or CANCELLED. penalty and total are
     * today's for a DUE bill and the ones that were paid otherwise. reference: only for the Society Admin and the
     * person who entered it. title: the name of an extra charge, missing for maintenance. paidPart: already paid in
     * parts. total: what is left with the penalty, or everything that was paid once the bill is PAID.
     */
    public record BillResponse(String billId, String period, String unitLabel, int amount, int penalty, int total,
                               String status, boolean late, LocalDate dueOn, String penaltyRemovedWhy,
                               String cancelReason, String paymentId, String method, String reference,
                               LocalDate paidOn, String receiptNo, String refuseReason, LocalDateTime remindedAt,
                               String title, int paidPart) {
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

    /** One payment of a bill. part: not the whole bill. */
    public record PaymentResponse(String paymentId, int amount, int penalty, boolean part, String method,
                                  String reference, LocalDate paidOn, String status, String refuseReason) {
    }

    /** total: with today's penalties. daysLate: of the oldest bill, 0 = not late. */
    public record FlatDues(String unitId, String unitLabel, int total, int daysLate, List<BillResponse> bills) {
    }

    /** All sent and unpaid bills of all months; flats with the highest sum first. */
    public record DuesResponse(long total, long notLate, long upTo30, long upTo90, long over90, List<FlatDues> flats) {
    }

    /** waiting: above the limit, it enters the ledger when a second person says yes. */
    public record ExpenseResponse(String expenseId, String title, int amount, LocalDate spentOn, boolean billAdded,
                                  String category, boolean byApp, boolean waiting) {
    }

    /** status: WAITING, YES, NO or BACK (taken back). mine: I asked, so somebody else has to decide. */
    public record ApprovalResponse(String requestId, String title, String category, int amount, LocalDate spentOn,
                                   boolean billAdded, String status, String askedBy, LocalDateTime askedAt,
                                   String decidedBy, String reason, boolean mine, boolean canDecide) {
    }

    /** limit: rupees; an expense above it needs a second person. 0 = off. canChange: the Society Admin. */
    public record ApprovalsResponse(int limit, boolean canChange, List<ApprovalResponse> requests) {
    }

    public record LimitRequest(Integer limit) {
    }

    /** yes=false needs a reason; from the person who asked it takes the expense back. */
    public record ApprovalDecision(boolean yes, String reason) {
    }

    public record IncomeRequest(String title, Integer amount, LocalDate receivedOn) {
    }

    /** Money that is not from bills. byApp: from a booking, it is corrected there. */
    public record IncomeResponse(String incomeId, String title, int amount, LocalDate receivedOn, boolean byApp) {
    }

    public record BudgetLine(String category, int planned, long spent) {
    }

    /** year: 2026 = April 2026 to March 2027. */
    public record BudgetResponse(int year, long planned, long spent, List<BudgetLine> lines) {
    }

    public record PlannedAmount(String category, Integer planned) {
    }

    public record BudgetRequest(Integer year, List<PlannedAmount> lines) {
    }

    /**
     * What every resident may see: totals and expenses, never which unit has not paid. payments: confirmed payments
     * of the month, also for bills of other months. moneyIn: fromBills and otherIncome. billsPaid of billsSent:
     * maintenance bills of this month. byApp in an expense: salaries or a booking.
     */
    public record LedgerResponse(String period, long moneyIn, int payments, int billsPaid, int billsSent,
                                 long moneyOut, long left, List<ExpenseResponse> expenses, long fromBills,
                                 List<IncomeResponse> otherIncome) {
    }

    /** A PDF or photo to open in the browser; works for a few minutes. */
    public record LinkResponse(String url) {
    }
}
