package com.jannetai.backend.society.billing;

import com.jannetai.backend.society.ProofMedia;
import com.jannetai.backend.society.SocietyContext;
import com.jannetai.backend.society.SocietyContext.CurrentSociety;
import com.jannetai.backend.society.SocietyJdbc;
import com.jannetai.backend.society.SocietyPermissions;
import com.jannetai.backend.society.audit.SocietyAudit;
import com.jannetai.backend.society.billing.BillingStore.BillRow;
import com.jannetai.backend.society.billing.BillingStore.ExpenseRow;
import com.jannetai.backend.society.billing.MoneyStore.IncomeRow;
import com.jannetai.backend.society.billing.dto.BillingDtos.BudgetLine;
import com.jannetai.backend.society.billing.dto.BillingDtos.BudgetRequest;
import com.jannetai.backend.society.billing.dto.BillingDtos.BudgetResponse;
import com.jannetai.backend.society.billing.dto.BillingDtos.ExpenseResponse;
import com.jannetai.backend.society.billing.dto.BillingDtos.IncomeRequest;
import com.jannetai.backend.society.billing.dto.BillingDtos.IncomeResponse;
import com.jannetai.backend.society.billing.dto.BillingDtos.LedgerResponse;
import com.jannetai.backend.society.billing.dto.BillingDtos.LinkResponse;
import com.jannetai.backend.society.billing.dto.BillingDtos.PlannedAmount;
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
import java.util.HashMap;
import java.util.List;
import java.util.Map;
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
    private final MoneyStore money;
    private final ProofMedia media;
    private final SocietyAudit audit;
    private final BillingPdf pdf;
    private final BillingFiles files;
    private final ExpenseApprovals approvals;

    public LedgerService(SocietyJdbc societyJdbc, BillingStore store, MoneyStore money, ProofMedia media, SocietyAudit audit,
                         BillingPdf pdf, BillingFiles files, ExpenseApprovals approvals) {
        this.societyJdbc = societyJdbc;
        this.store = store;
        this.money = money;
        this.media = media;
        this.audit = audit;
        this.pdf = pdf;
        this.files = files;
        this.approvals = approvals;
    }

    public ExpenseResponse addExpense(String title, Integer amount, LocalDate spentOn, String category,
                                      MultipartFile photo) {
        CurrentSociety society = SocietyPermissions.requireMoney();
        String kind = category == null ? "OTHER" : category;
        if (!MoneyStore.CATEGORIES.contains(kind)) {
            throw new IllegalArgumentException("Unknown kind of expense");
        }
        String name = name(title);
        check(amount);
        LocalDate day = lastYear(spentOn);
        String id = UUID.randomUUID().toString();
        String key = photo == null || photo.isEmpty() ? null
                : media.storeIn(photo, "society/" + society.publicId() + "/expenses/" + id);
        ExpenseRow row = new ExpenseRow(id, name, amount, day, key, kind, "MANUAL");
        int limit = approvals.limit();
        if (limit > 0 && amount > limit) {
            approvals.ask(row);
            return new ExpenseResponse(id, name, amount, day, key != null, kind, false, true);
        }
        store.insertExpense(societyJdbc.current(), row, society.userId());
        audit.record("EXPENSE_ADDED", "EXPENSE", id, describe(row));
        return toResponse(row);
    }

    /** A wrong expense leaves the ledger; it stays in the database and the audit log with the reason. */
    public void removeExpense(String expenseId, String reason) {
        SocietyPermissions.requireMoney();
        String why = BillingRules.reason(reason);
        NamedParameterJdbcTemplate db = societyJdbc.current();
        ExpenseRow row = expense(db, expenseId);
        if ("BOOKING".equals(row.source())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This belongs to a booking and cannot be removed here");
        }
        if ("SALARY".equals(row.source())) {
            // The people of this payment are unpaid again and can be paid with the right days.
            money.forgetSalaries(db, expenseId);
        }
        if (store.removeExpense(db, expenseId, why, LocalDateTime.now())) {
            audit.record("EXPENSE_REMOVED", "EXPENSE", expenseId, describe(row) + ": " + why);
        }
    }

    // ----- other income -----

    public IncomeResponse addIncome(IncomeRequest request) {
        CurrentSociety society = SocietyPermissions.requireMoney();
        check(request.amount());
        IncomeRow row = new IncomeRow(UUID.randomUUID().toString(), name(request.title()), request.amount(),
                lastYear(request.receivedOn()), "MANUAL");
        money.insertIncome(societyJdbc.current(), row, society.userId());
        audit.record("INCOME_ADDED", "INCOME", row.publicId(), describe(row));
        return toResponse(row);
    }

    public void removeIncome(String incomeId, String reason) {
        SocietyPermissions.requireMoney();
        String why = BillingRules.reason(reason);
        NamedParameterJdbcTemplate db = societyJdbc.current();
        IncomeRow row = money.income(db, incomeId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Income not found"));
        if (!"MANUAL".equals(row.source())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This belongs to a booking. Correct it in Facilities");
        }
        if (money.removeIncome(db, incomeId, why, LocalDateTime.now())) {
            audit.record("INCOME_REMOVED", "INCOME", incomeId, describe(row) + ": " + why);
        }
    }

    // ----- budget of a financial year -----

    /** year: 2026 = April 2026 to March 2027; missing = the running one. */
    public BudgetResponse budget(Integer year) {
        SocietyPermissions.requireTeam();
        LocalDate today = BillingRules.today();
        int start = year == null ? today.getYear() - (today.getMonthValue() < 4 ? 1 : 0) : year;
        checkYear(start);
        NamedParameterJdbcTemplate db = societyJdbc.current();
        Map<String, Integer> planned = money.budget(db, start);
        Map<String, Long> spent = money.spentByCategory(db, LocalDate.of(start, 4, 1), LocalDate.of(start + 1, 3, 31));
        List<BudgetLine> lines = MoneyStore.CATEGORIES.stream()
                .map(c -> new BudgetLine(c, planned.getOrDefault(c, 0), spent.getOrDefault(c, 0L))).toList();
        return new BudgetResponse(start, lines.stream().mapToLong(BudgetLine::planned).sum(),
                lines.stream().mapToLong(BudgetLine::spent).sum(), lines);
    }

    public BudgetResponse saveBudget(BudgetRequest request) {
        CurrentSociety society = SocietyPermissions.requireMoney();
        if (request.year() == null || request.lines() == null) {
            throw new IllegalArgumentException("Year and amounts are missing");
        }
        checkYear(request.year());
        Map<String, Integer> planned = new HashMap<>();
        for (PlannedAmount line : request.lines()) {
            if (!MoneyStore.CATEGORIES.contains(line.category()) || line.planned() == null || line.planned() < 0
                    || line.planned() > 1_000_000_000) {
                throw new IllegalArgumentException("Enter whole rupees for each kind of expense");
            }
            planned.put(line.category(), line.planned());
        }
        societyJdbc.inTransaction(db -> {
            money.saveBudget(db, request.year(), planned, society.userId());
            return null;
        });
        BudgetResponse budget = budget(request.year());
        audit.record("BUDGET_SAVED", "SOCIETY", society.publicId(), request.year() + "-" + (request.year() + 1) % 100
                + ": " + BillingRules.rupees(budget.planned()));
        return budget;
    }

    private static void checkYear(int year) {
        if (Math.abs(year - BillingRules.today().getYear()) > 5) {
            throw new IllegalArgumentException("Choose a year near this one");
        }
    }

    public LinkResponse expensePhoto(String expenseId) {
        SocietyPermissions.requireTeam();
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
        List<IncomeResponse> income = money.incomes(db, month.atDay(1), month.atEndOfMonth()).stream()
                .map(LedgerService::toResponse).toList();
        long in = received[1] + income.stream().mapToLong(IncomeResponse::amount).sum();
        long out = expenses.stream().mapToLong(ExpenseResponse::amount).sum();
        List<String> bills = store.bills(db, month.toString()).stream()
                .filter(b -> b.title() == null).map(BillRow::status)
                .filter(s -> !s.equals("DRAFT") && !s.equals("CANCELLED")).toList();
        return new LedgerResponse(month.toString(), in, (int) received[0],
                (int) bills.stream().filter("PAID"::equals).count(), bills.size(), out, in - out, expenses, received[1],
                income);
    }

    public LinkResponse ledgerPdf(String period) {
        LedgerResponse ledger = ledger(period);
        return files.link("ledger-" + ledger.period() + ".pdf",
                pdf.ledger(SocietyContext.require().name(), ledger));
    }

    /** Residents and the admin team; guards and workers do not need the society's accounts. */
    private static void requireReader() {
        if (!SocietyContext.require().hasAnyRole(SocietyRole.OWNER, SocietyRole.CO_OWNER, SocietyRole.TENANT, SocietyRole.FAMILY,
                SocietyRole.SOCIETY_ADMIN, SocietyRole.TREASURER, SocietyRole.COMMITTEE)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only residents can see the ledger");
        }
    }

    private ExpenseRow expense(NamedParameterJdbcTemplate db, String expenseId) {
        return store.expense(db, expenseId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Expense not found"));
    }

    private static ExpenseResponse toResponse(ExpenseRow e) {
        return new ExpenseResponse(e.publicId(), e.title(), e.amount(), e.spentOn(), e.photoKey() != null, e.category(),
                !"MANUAL".equals(e.source()), false);
    }

    private static IncomeResponse toResponse(IncomeRow i) {
        return new IncomeResponse(i.publicId(), i.title(), i.amount(), i.receivedOn(), !"MANUAL".equals(i.source()));
    }

    private static String describe(IncomeRow i) {
        return i.title() + ", " + BillingRules.rupees(i.amount()) + ", " + BillingRules.day(i.receivedOn());
    }

    private static String name(String title) {
        String name = GateRules.optional(title, 80, "Name");
        if (name == null) {
            throw new IllegalArgumentException("Write what the money was for");
        }
        return name;
    }

    private static void check(Integer amount) {
        if (amount == null || amount < 1 || amount > MAX_EXPENSE) {
            throw new IllegalArgumentException("Enter the amount in whole rupees");
        }
    }

    private static LocalDate lastYear(LocalDate day) {
        LocalDate today = BillingRules.today();
        if (day == null) {
            return today;
        }
        if (day.isAfter(today) || day.isBefore(today.minusYears(1))) {
            throw new IllegalArgumentException("Choose a day in the last year");
        }
        return day;
    }

    private static String describe(ExpenseRow e) {
        return e.title() + ", " + BillingRules.rupees(e.amount()) + ", " + BillingRules.day(e.spentOn());
    }
}
