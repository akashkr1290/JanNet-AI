package com.jannetai.backend.society.billing;

import com.jannetai.backend.society.ProofMedia;
import com.jannetai.backend.society.SocietyContext;
import com.jannetai.backend.society.SocietyContext.CurrentSociety;
import com.jannetai.backend.society.SocietyJdbc;
import com.jannetai.backend.society.SocietyPermissions;
import com.jannetai.backend.society.audit.SocietyAudit;
import com.jannetai.backend.society.billing.BillingStore.BillRow;
import com.jannetai.backend.society.billing.BillingStore.ExpenseRow;
import com.jannetai.backend.society.billing.dto.BillingDtos.ExpenseResponse;
import com.jannetai.backend.society.billing.dto.BillingDtos.LedgerResponse;
import com.jannetai.backend.society.billing.dto.BillingDtos.LinkResponse;
import com.jannetai.backend.society.entity.SocietyRole;
import com.jannetai.backend.society.gate.GateRules;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.List;
import java.util.UUID;

/**
 * What the society spent, and the ledger every resident can read: money in, money out, what is left. The ledger never
 * says which unit has not paid. The photo of an expense's bill is only for the Society Admin, because it can show
 * somebody's bank details or phone number.
 */
@Service
public class LedgerService {

    static final int MAX_EXPENSE = 100_000_000;

    private final SocietyJdbc societyJdbc;
    private final BillingStore store;
    private final ProofMedia media;
    private final SocietyAudit audit;
    private final BillingPdf pdf;
    private final BillingFiles files;

    public LedgerService(SocietyJdbc societyJdbc, BillingStore store, ProofMedia media, SocietyAudit audit,
                         BillingPdf pdf, BillingFiles files) {
        this.societyJdbc = societyJdbc;
        this.store = store;
        this.media = media;
        this.audit = audit;
        this.pdf = pdf;
        this.files = files;
    }

    public ExpenseResponse addExpense(String title, Integer amount, LocalDate spentOn, MultipartFile photo) {
        CurrentSociety society = SocietyPermissions.requireAdmin();
        String name = GateRules.optional(title, 80, "Name");
        LocalDate today = BillingRules.today();
        LocalDate day = spentOn == null ? today : spentOn;
        if (name == null) {
            throw new IllegalArgumentException("Write what the money was for");
        }
        if (amount == null || amount < 1 || amount > MAX_EXPENSE) {
            throw new IllegalArgumentException("Enter the amount in whole rupees");
        }
        if (day.isAfter(today) || day.isBefore(today.minusYears(1))) {
            throw new IllegalArgumentException("Choose a day in the last year");
        }
        String id = UUID.randomUUID().toString();
        String key = photo == null || photo.isEmpty() ? null
                : media.storeIn(photo, "society/" + society.publicId() + "/expenses/" + id);
        ExpenseRow row = new ExpenseRow(id, name, amount, day, key);
        store.insertExpense(societyJdbc.current(), row, society.userId());
        audit.record("EXPENSE_ADDED", "EXPENSE", id, describe(row));
        return toResponse(row);
    }

    /** A wrong expense leaves the ledger; it stays in the database and the audit log with the reason. */
    public void removeExpense(String expenseId, String reason) {
        SocietyPermissions.requireAdmin();
        String why = BillingRules.reason(reason);
        NamedParameterJdbcTemplate db = societyJdbc.current();
        ExpenseRow row = expense(db, expenseId);
        if (store.removeExpense(db, expenseId, why, LocalDateTime.now())) {
            audit.record("EXPENSE_REMOVED", "EXPENSE", expenseId, describe(row) + ": " + why);
        }
    }

    public LinkResponse expensePhoto(String expenseId) {
        SocietyPermissions.requireAdmin();
        ExpenseRow row = expense(societyJdbc.current(), expenseId);
        if (row.photoKey() == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "This expense has no photo");
        }
        return new LinkResponse(media.url(row.photoKey()));
    }

    public LedgerResponse ledger(String period) {
        requireReader();
        LocalDate today = BillingRules.today();
        YearMonth month = period == null ? YearMonth.from(today) : BillingRules.month(period);
        if (month.isAfter(YearMonth.from(today))) {
            throw new IllegalArgumentException("Choose this month or an earlier one");
        }
        NamedParameterJdbcTemplate db = societyJdbc.current();
        long[] received = store.received(db, month.atDay(1), month.atEndOfMonth());
        List<ExpenseResponse> expenses = store.expenses(db, month.atDay(1), month.atEndOfMonth()).stream()
                .map(LedgerService::toResponse).toList();
        long out = expenses.stream().mapToLong(ExpenseResponse::amount).sum();
        List<String> bills = store.bills(db, month.toString()).stream().map(BillRow::status)
                .filter(s -> !s.equals("DRAFT") && !s.equals("CANCELLED")).toList();
        return new LedgerResponse(month.toString(), received[1], (int) received[0],
                (int) bills.stream().filter("PAID"::equals).count(), bills.size(), out, received[1] - out, expenses);
    }

    public LinkResponse ledgerPdf(String period) {
        LedgerResponse ledger = ledger(period);
        return files.link("ledger-" + ledger.period() + ".pdf",
                pdf.ledger(SocietyContext.require().name(), ledger));
    }

    /** Residents and the Society Admin; guards and workers do not need the society's accounts. */
    private static void requireReader() {
        if (!SocietyContext.require().hasAnyRole(SocietyRole.OWNER, SocietyRole.CO_OWNER, SocietyRole.TENANT, SocietyRole.FAMILY,
                SocietyRole.SOCIETY_ADMIN)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only residents can see the ledger");
        }
    }

    private ExpenseRow expense(NamedParameterJdbcTemplate db, String expenseId) {
        return store.expense(db, expenseId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Expense not found"));
    }

    private static ExpenseResponse toResponse(ExpenseRow e) {
        return new ExpenseResponse(e.publicId(), e.title(), e.amount(), e.spentOn(), e.photoKey() != null);
    }

    private static String describe(ExpenseRow e) {
        return e.title() + ", " + BillingRules.rupees(e.amount()) + ", " + BillingRules.day(e.spentOn());
    }
}
