package com.jannetai.backend.society.billing;

import com.jannetai.backend.society.billing.BillingStore.BillRow;
import com.jannetai.backend.society.billing.BillingStore.PenaltyRule;
import com.jannetai.backend.society.gate.GateRules;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.Locale;
import java.util.regex.Pattern;

/** Pure billing rules (no database). Amounts are whole rupees, dates are Indian dates. */
public final class BillingRules {

    static final int MAX_AMOUNT = 1_000_000;
    private static final Pattern UPI_ID = Pattern.compile("^[A-Za-z0-9._-]{2,64}@[A-Za-z][A-Za-z0-9]{1,63}$");
    private static final DateTimeFormatter MONTH = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH);
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH);

    private BillingRules() {
    }

    public static LocalDate today() {
        return LocalDate.now(GateRules.ZONE);
    }

    /**
     * The penalty of an unpaid bill on a day: none until the extra days are over, then the rule's amount for every
     * started month. It never grows above what is still due.
     */
    static int penalty(int amount, LocalDate dueOn, PenaltyRule rule, boolean removed, LocalDate day) {
        if (removed || dueOn == null || "NONE".equals(rule.kind())) {
            return 0;
        }
        LocalDate first = dueOn.plusDays(rule.graceDays() + 1L);
        if (day.isBefore(first)) {
            return 0;
        }
        long months = 1 + ChronoUnit.MONTHS.between(first, day);
        BigDecimal perMonth = "FIXED".equals(rule.kind()) ? BigDecimal.valueOf(rule.amount())
                : rule.percent().multiply(BigDecimal.valueOf(amount)).movePointLeft(2);
        long total = perMonth.multiply(BigDecimal.valueOf(months)).setScale(0, RoundingMode.HALF_UP).longValue();
        return (int) Math.min(total, amount);
    }

    static int penalty(BillRow bill, LocalDate day) {
        return penalty(bill.rest(), bill.dueOn(), bill.rule(), bill.penaltyRemovedWhy() != null, day);
    }

    static boolean late(BillRow bill, LocalDate day) {
        return "DUE".equals(bill.status()) && day.isAfter(bill.dueOn());
    }

    /** "2026-12", at most a year back and one month ahead. */
    static YearMonth billMonth(String period, LocalDate today) {
        YearMonth month = month(period);
        YearMonth now = YearMonth.from(today);
        if (month.isBefore(now.minusMonths(12)) || month.isAfter(now.plusMonths(1))) {
            throw new IllegalArgumentException("Choose a month from the last year or the next month");
        }
        return month;
    }

    static YearMonth month(String period) {
        try {
            if (period != null && period.length() == 7) {
                YearMonth month = YearMonth.parse(period);
                if (month.getYear() >= 2000 && month.getYear() < 2100) {
                    return month;
                }
            }
        } catch (DateTimeException ex) {
            // answered below
        }
        throw new IllegalArgumentException("Month must look like 2026-12");
    }

    /** The society's pay-by day of the bill's month, or ten days from today when that day is over. */
    static LocalDate defaultDueOn(YearMonth month, int payByDay, LocalDate today) {
        LocalDate day = month.atDay(payByDay);
        return day.isAfter(today) ? day : today.plusDays(10);
    }

    /** The day money was paid: not in the future and not longer ago than 90 days. */
    static LocalDate paidOn(LocalDate paidOn, LocalDate today) {
        if (paidOn == null) {
            return today;
        }
        if (paidOn.isAfter(today) || paidOn.isBefore(today.minusDays(90))) {
            throw new IllegalArgumentException("Choose the day of the payment, at most 90 days ago");
        }
        return paidOn;
    }

    static String cleanUtr(String utr) {
        String digits = utr == null ? "" : utr.replaceAll("\\s", "");
        if (!digits.matches("[0-9]{12}")) {
            throw new IllegalArgumentException("The UTR number has 12 digits. You find it in your UPI app");
        }
        return digits;
    }

    static String cleanUpiId(String upiId) {
        String id = upiId == null ? "" : upiId.strip();
        if (id.isEmpty()) {
            return null;
        }
        if (!UPI_ID.matcher(id).matches()) {
            throw new IllegalArgumentException("This is not a UPI ID. It looks like name@bank");
        }
        return id;
    }

    static String reason(String reason) {
        String text = GateRules.optional(reason, 200, "Reason");
        if (text == null) {
            throw new IllegalArgumentException("Write the reason");
        }
        return text;
    }

    /** Opens any UPI app with the society, the amount and a note filled in. */
    static String upiLink(String upiId, String societyName, int amount, String note) {
        return "upi://pay?pa=" + enc(upiId) + "&pn=" + enc(societyName) + "&am=" + amount + ".00&cu=INR&tn=" + enc(note);
    }

    private static String enc(String text) {
        return URLEncoder.encode(text, StandardCharsets.UTF_8).replace("+", "%20");
    }

    static String receiptNo(long paymentId) {
        return "R-" + String.format("%06d", paymentId);
    }

    static String monthName(String period) {
        return YearMonth.parse(period).format(MONTH);
    }

    /** "December 2026" for the maintenance bill, else the name of the extra charge. */
    static String what(String title, String period) {
        return title == null ? monthName(period) : title;
    }

    static String what(BillRow bill) {
        return what(bill.title(), bill.period());
    }

    static String day(LocalDate day) {
        return day.format(DAY);
    }

    /** 230000 -> "Rs 2,30,000" (Indian grouping; "Rs" because the PDF font has no rupee sign). */
    static String rupees(long amount) {
        String digits = Long.toString(Math.abs(amount));
        StringBuilder out = new StringBuilder(digits.length() > 3 ? digits.substring(digits.length() - 3) : digits);
        for (int end = digits.length() - 3; end > 0; end -= 2) {
            out.insert(0, digits.substring(Math.max(0, end - 2), end) + ",");
        }
        return (amount < 0 ? "- Rs " : "Rs ") + out;
    }
}
