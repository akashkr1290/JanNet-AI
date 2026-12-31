package com.jannetai.backend.society.staffpay.dto;

import java.time.LocalDate;
import java.util.List;

/** Attendance and salary of guards, workers and the maintenance team for the Society Admin. */
public final class StaffPayDtos {

    private StaffPayDtos() {
    }

    /**
     * workedDays: days of the month (1 to 31) on which duty started. days and amount: worked out from the attendance, or
     * what was paid when paidOn is set. monthlyPay and amount are 0 until the pay is entered.
     */
    public record StaffMember(long staffId, String name, String role, boolean onDuty, List<Integer> workedDays,
                              int monthlyPay, int baseDays, int days, int amount, LocalDate paidOn) {
    }

    public record StaffMonth(String period, int onDutyNow, long toPay, long paid, List<StaffMember> staff) {
    }

    /** monthlyPay rupees for baseDays working days. */
    public record PayRequest(Integer monthlyPay, Integer baseDays) {
    }

    /** days: for example with paid leave; may be more than the working days for extra work. */
    public record PayItem(long staffId, Integer days) {
    }

    public record PayMonthRequest(String period, List<PayItem> staff) {
    }
}
