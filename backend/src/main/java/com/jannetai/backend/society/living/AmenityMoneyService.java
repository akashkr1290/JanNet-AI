package com.jannetai.backend.society.living;

import com.jannetai.backend.society.SocietyAlerts;
import com.jannetai.backend.society.SocietyContext.CurrentSociety;
import com.jannetai.backend.society.SocietyJdbc;
import com.jannetai.backend.society.SocietyPermissions;
import com.jannetai.backend.society.audit.SocietyAudit;
import com.jannetai.backend.society.billing.BillingStore;
import com.jannetai.backend.society.billing.BillingStore.ExpenseRow;
import com.jannetai.backend.society.billing.MoneyStore;
import com.jannetai.backend.society.billing.MoneyStore.IncomeRow;
import com.jannetai.backend.society.gate.GateRules;
import com.jannetai.backend.society.living.LivingStore.BookingMoneyRow;
import com.jannetai.backend.society.living.dto.LivingDtos.BookingMoneyResponse;
import com.jannetai.backend.society.living.dto.LivingDtos.BookingPaidRequest;
import com.jannetai.backend.society.living.dto.LivingDtos.BookingSettleRequest;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Price and deposit of bookings. The Society Admin marks them as paid when the money arrived. The price is income of the
 * society from then on. The deposit only becomes income when the society keeps a part of it. When a paid booking is
 * cancelled, giving the price back is an expense of that day, so the ledger of an earlier month never changes.
 */
@Service
public class AmenityMoneyService {

    private static final Set<String> METHODS = Set.of("UPI", "CASH", "CHEQUE", "BANK");

    private final SocietyJdbc societyJdbc;
    private final LivingStore store;
    private final MoneyStore money;
    private final BillingStore expenses;
    private final SocietyAlerts alerts;
    private final SocietyAudit audit;

    public AmenityMoneyService(SocietyJdbc societyJdbc, LivingStore store, MoneyStore money, BillingStore expenses,
                               SocietyAlerts alerts, SocietyAudit audit) {
        this.societyJdbc = societyJdbc;
        this.store = store;
        this.money = money;
        this.expenses = expenses;
        this.alerts = alerts;
        this.audit = audit;
    }

    /** What is not finished: not paid yet, paid and coming, or something to give back. */
    public List<BookingMoneyResponse> list() {
        SocietyPermissions.requireMoney();
        return store.bookingMoney(societyJdbc.current(), today().minusDays(180)).stream()
                .map(b -> new BookingMoneyResponse(b.publicId(), b.amenityName(), b.day(), b.startHour(), b.endHour(),
                        b.unitLabel(), b.price(), b.deposit(), state(b), b.cancelled(), b.paidOn(), b.paidMethod(), back(b)))
                .filter(b -> !"DONE".equals(b.state())).toList();
    }

    public List<BookingMoneyResponse> paid(String bookingId, BookingPaidRequest request) {
        CurrentSociety society = SocietyPermissions.requireMoney();
        if (request.method() == null || !METHODS.contains(request.method())) {
            throw new IllegalArgumentException("Choose UPI, cash, cheque or bank transfer");
        }
        LocalDate today = today();
        LocalDate day = request.paidOn() == null ? today : request.paidOn();
        if (day.isAfter(today) || day.isBefore(today.minusDays(90))) {
            throw new IllegalArgumentException("Choose the day of the payment, at most 90 days ago");
        }
        BookingMoneyRow b = societyJdbc.inTransaction(db -> {
            BookingMoneyRow row = locked(db, bookingId);
            require(row, "UNPAID", "This booking is already paid or was cancelled");
            String income = row.price() == 0 ? null
                    : income(db, "Booking: " + row.amenityName(), row.price(), day, society.userId());
            store.bookingPaid(db, row.id(), day, request.method(), income);
            return row;
        });
        audit.record("BOOKING_PAID", "BOOKING", bookingId, describe(b) + ", Rs " + (b.price() + b.deposit()));
        alerts.alertUser(b.createdByUserId(), society.name() + ": payment arrived", "Rs " + (b.price() + b.deposit())
                + " for " + b.amenityName() + " on " + b.day() + " arrived.");
        return list();
    }

    /** Marked as paid by mistake. */
    public List<BookingMoneyResponse> notPaid(String bookingId) {
        SocietyPermissions.requireMoney();
        BookingMoneyRow b = societyJdbc.inTransaction(db -> {
            BookingMoneyRow row = locked(db, bookingId);
            if (row.paidOn() == null || row.settledOn() != null) {
                throw conflict("This booking is not paid or already finished");
            }
            if (row.incomeId() != null) {
                money.removeIncome(db, row.incomeId(), "Booking was marked as paid by mistake", LocalDateTime.now());
            }
            store.bookingPaid(db, row.id(), null, null, null);
            return row;
        });
        audit.record("BOOKING_NOT_PAID", "BOOKING", bookingId, describe(b));
        return list();
    }

    /** Money given back: the deposit after the day, or price and deposit of a cancelled booking, less what is kept. */
    public List<BookingMoneyResponse> settle(String bookingId, BookingSettleRequest request) {
        CurrentSociety society = SocietyPermissions.requireMoney();
        int kept = request.kept() == null ? 0 : request.kept();
        String reason = GateRules.optional(request.reason(), 200, "Reason");
        if (kept > 0 && reason == null) {
            throw new IllegalArgumentException("Write why the society keeps a part");
        }
        LocalDate today = today();
        BookingMoneyRow b = societyJdbc.inTransaction(db -> {
            BookingMoneyRow row = locked(db, bookingId);
            require(row, "GIVE_BACK", "There is nothing to give back for this booking now");
            if (kept < 0 || kept > back(row)) {
                throw new IllegalArgumentException("The society can keep at most Rs " + back(row));
            }
            // The price is in the ledger as income already; only the difference is new.
            int change = kept - (row.cancelled() ? row.price() : 0);
            if (change > 0) {
                income(db, "Kept from a booking: " + row.amenityName(), change, today, society.userId());
            } else if (change < 0) {
                expenses.insertExpense(db, new ExpenseRow(UUID.randomUUID().toString(),
                        GateRules.truncate("Booking money given back: " + row.amenityName(), 80), -change, today, null,
                        "OTHER", "BOOKING"), society.userId());
            }
            store.bookingSettled(db, row.id(), today, kept);
            return row;
        });
        int given = back(b) - kept;
        audit.record("BOOKING_SETTLED", "BOOKING", bookingId, describe(b) + ", given back Rs " + given
                + (kept == 0 ? "" : ", kept Rs " + kept + ": " + reason));
        alerts.alertUser(b.createdByUserId(), society.name() + ": booking money", "Rs " + given + " for "
                + b.amenityName() + " on " + b.day() + " given back." + (kept == 0 ? "" : " Rs " + kept + " kept: " + reason));
        return list();
    }

    // ----- helpers -----

    private String income(NamedParameterJdbcTemplate db, String title, int amount, LocalDate day, long userId) {
        String id = UUID.randomUUID().toString();
        money.insertIncome(db, new IncomeRow(id, GateRules.truncate(title, 80), amount, day, "BOOKING"), userId);
        return id;
    }

    private BookingMoneyRow locked(NamedParameterJdbcTemplate db, String bookingId) {
        return store.bookingMoney(db, bookingId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Booking not found"));
    }

    private static void require(BookingMoneyRow b, String state, String message) {
        if (!state.equals(state(b))) {
            throw conflict(message);
        }
    }

    /** UNPAID, PAID (nothing to do before the day is over), GIVE_BACK or DONE. */
    private static String state(BookingMoneyRow b) {
        if (b.settledOn() != null || b.price() + b.deposit() == 0) {
            return "DONE";
        }
        if (b.paidOn() == null) {
            return b.cancelled() ? "DONE" : "UNPAID";
        }
        if (b.cancelled()) {
            return "GIVE_BACK";
        }
        boolean over = !LocalDateTime.now().atOffset(ZoneOffset.UTC).atZoneSameInstant(GateRules.ZONE).toLocalDateTime()
                .isBefore(b.day().atStartOfDay().plusHours(b.endHour()));
        return !over ? "PAID" : b.deposit() > 0 ? "GIVE_BACK" : "DONE";
    }

    private static int back(BookingMoneyRow b) {
        return b.deposit() + (b.cancelled() ? b.price() : 0);
    }

    private static String describe(BookingMoneyRow b) {
        return b.amenityName() + ", " + b.unitLabel() + ", " + b.day();
    }

    private static LocalDate today() {
        return GateRules.indianDate(LocalDateTime.now());
    }

    private static ResponseStatusException conflict(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT, message);
    }
}
