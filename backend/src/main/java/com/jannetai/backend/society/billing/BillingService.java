package com.jannetai.backend.society.billing;

import com.jannetai.backend.society.SocietyAlerts;
import com.jannetai.backend.society.SocietyContext.CurrentSociety;
import com.jannetai.backend.society.SocietyJdbc;
import com.jannetai.backend.society.SocietyPermissions;
import com.jannetai.backend.society.audit.SocietyAudit;
import com.jannetai.backend.society.billing.BillingStore.BillRow;
import com.jannetai.backend.society.billing.BillingStore.PenaltyRule;
import com.jannetai.backend.society.billing.BillingStore.SettingsRow;
import com.jannetai.backend.society.billing.dto.BillingDtos.AmountRequest;
import com.jannetai.backend.society.billing.dto.BillingDtos.BillResponse;
import com.jannetai.backend.society.billing.dto.BillingDtos.BillingSettings;
import com.jannetai.backend.society.billing.dto.BillingDtos.CountResponse;
import com.jannetai.backend.society.billing.dto.BillingDtos.DuesResponse;
import com.jannetai.backend.society.billing.dto.BillingDtos.ExtraChargeRequest;
import com.jannetai.backend.society.billing.dto.BillingDtos.FlatDues;
import com.jannetai.backend.society.billing.dto.BillingDtos.MonthResponse;
import com.jannetai.backend.society.entity.MembershipStatus;
import com.jannetai.backend.society.entity.SocietyMembership;
import com.jannetai.backend.society.entity.SocietyRole;
import com.jannetai.backend.society.gate.GateRules;
import com.jannetai.backend.society.repository.SocietyMembershipRepository;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * The Society Admin's side of maintenance bills: settings, drafts, sending, reminders and corrections.
 *
 * <p>Bills are made as drafts first, by hand or on the chosen day of the month, and only reach the residents when the
 * Society Admin sends them.
 */
@Service
public class BillingService {

    /** The unit's people who are told about its bills. */
    static final Set<SocietyRole> PAYERS = Set.of(SocietyRole.OWNER, SocietyRole.CO_OWNER, SocietyRole.TENANT);
    static final int REMIND_AGAIN_HOURS = 24;

    private final SocietyJdbc societyJdbc;
    private final BillingStore store;
    private final BillViews views;
    private final SocietyMembershipRepository membershipRepository;
    private final SocietyAlerts alerts;
    private final SocietyAudit audit;

    public BillingService(SocietyJdbc societyJdbc, BillingStore store, BillViews views,
                          SocietyMembershipRepository membershipRepository, SocietyAlerts alerts, SocietyAudit audit) {
        this.societyJdbc = societyJdbc;
        this.store = store;
        this.views = views;
        this.membershipRepository = membershipRepository;
        this.alerts = alerts;
        this.audit = audit;
    }

    // ----- settings -----

    public BillingSettings settings() {
        SocietyPermissions.requireMoney();
        return toSettings(store.settings(societyJdbc.current(), false));
    }

    public BillingSettings saveSettings(BillingSettings wanted) {
        CurrentSociety society = SocietyPermissions.requireMoney();
        String upiId = BillingRules.cleanUpiId(wanted.upiId());
        if (!society.hasRole(SocietyRole.SOCIETY_ADMIN)
                && !Objects.equals(upiId, store.settings(societyJdbc.current(), false).upiId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only the Society Admin can change the UPI ID");
        }
        PenaltyRule rule = switch (wanted.penaltyKind()) {
            case "FIXED" -> new PenaltyRule("FIXED", wanted.penaltyAmount(), java.math.BigDecimal.ZERO, wanted.graceDays());
            case "PERCENT" -> new PenaltyRule("PERCENT", 0, wanted.penaltyPercent(), wanted.graceDays());
            default -> new PenaltyRule("NONE", 0, java.math.BigDecimal.ZERO, wanted.graceDays());
        };
        if ("FIXED".equals(rule.kind()) && (rule.amount() < 1 || rule.amount() > wanted.unitAmount())) {
            throw new IllegalArgumentException("The penalty is at least 1 rupee and at most the amount per unit");
        }
        if ("PERCENT".equals(rule.kind()) && rule.percent().signum() == 0) {
            throw new IllegalArgumentException("Enter the percent per month");
        }
        if (wanted.autoCreate() && wanted.unitAmount() == 0) {
            throw new IllegalArgumentException("Enter the amount per unit first");
        }
        SettingsRow[] rows = societyJdbc.inTransaction(db -> {
            SettingsRow old = store.settings(db, true);
            store.saveSettings(db, new SettingsRow(wanted.autoCreate(), wanted.createDay(), wanted.payByDay(),
                    wanted.unitAmount(), rule, upiId, old.lastAutoPeriod()), society.userId());
            return new SettingsRow[]{old, store.settings(db, false)};
        });
        BillingSettings after = toSettings(rows[1]);
        if (!toSettings(rows[0]).equals(after)) {
            audit.record("BILL_SETTINGS", "SOCIETY", society.publicId(), describe(after));
        }
        if (!Objects.equals(rows[0].upiId(), upiId)) {
            // Whoever changes this redirects everybody's money: the team must hear about it.
            alerts.alertRoles(society.societyId(), SocietyRole.TEAM, society.userId(),
                    society.name() + ": UPI ID changed", "The UPI ID for maintenance payments is now "
                            + (upiId == null ? "empty" : upiId) + ".");
        }
        return after;
    }

    private static BillingSettings toSettings(SettingsRow s) {
        return new BillingSettings(s.autoCreate(), s.createDay(), s.payByDay(), s.unitAmount(), s.rule().kind(),
                s.rule().amount(), s.rule().percent().stripTrailingZeros().scale() < 0
                ? s.rule().percent().setScale(0) : s.rule().percent().stripTrailingZeros(), s.rule().graceDays(), s.upiId());
    }

    private static String describe(BillingSettings s) {
        String penalty = switch (s.penaltyKind()) {
            case "FIXED" -> BillingRules.rupees(s.penaltyAmount()) + " a month";
            case "PERCENT" -> s.penaltyPercent().toPlainString() + "% a month";
            default -> "none";
        };
        return BillingRules.rupees(s.unitAmount()) + " per unit, pay by day " + s.payByDay() + ", automatic "
                + (s.autoCreate() ? "on day " + s.createDay() : "off") + ", penalty " + penalty + " after "
                + s.graceDays() + " extra days, UPI " + (s.upiId() == null ? "none" : s.upiId());
    }

    // ----- a month of bills -----

    public MonthResponse month(String period) {
        CurrentSociety society = SocietyPermissions.requireMoney();
        return month(society, societyJdbc.current(), period == null ? YearMonth.from(BillingRules.today()).toString()
                : BillingRules.month(period).toString());
    }

    private MonthResponse month(CurrentSociety society, NamedParameterJdbcTemplate db, String period) {
        List<BillResponse> bills = views.of(society, db, store.bills(db, period));
        List<BillResponse> sent = bills.stream()
                .filter(b -> !b.status().equals("DRAFT") && !b.status().equals("CANCELLED")).toList();
        List<BillResponse> paid = sent.stream().filter(b -> b.status().equals("PAID")).toList();
        List<BillResponse> open = sent.stream().filter(b -> !b.status().equals("PAID")).toList();
        return new MonthResponse(period, (int) bills.stream().filter(b -> b.status().equals("DRAFT")).count(),
                sent.stream().mapToLong(BillResponse::amount).sum(), sent.size(),
                paid.stream().mapToLong(BillResponse::total).sum() + open.stream().mapToLong(BillResponse::paidPart).sum(),
                paid.size(), open.stream().mapToLong(b -> b.amount() - b.paidPart()).sum(), open.size(),
                BillingRules.defaultDueOn(YearMonth.parse(period), store.settings(db, false).payByDay(),
                        BillingRules.today()), bills);
    }

    /** Drafts for every active unit without a bill of this month. */
    public MonthResponse createDrafts(String period) {
        CurrentSociety society = SocietyPermissions.requireMoney();
        String month = BillingRules.billMonth(period, BillingRules.today()).toString();
        int made = societyJdbc.inTransaction(db -> {
            store.settings(db, true);
            return store.createDrafts(db, month);
        });
        NamedParameterJdbcTemplate db = societyJdbc.current();
        MonthResponse result = month(society, db, month);
        if (made == 0 && result.drafts() == 0) {
            throw conflict(result.bills().isEmpty() ? "Add your units and enter the amount per unit in Bill settings first"
                    : "Every unit already has a bill for this month");
        }
        return result;
    }

    public MonthResponse deleteDrafts(String period) {
        CurrentSociety society = SocietyPermissions.requireMoney();
        String month = BillingRules.month(period).toString();
        NamedParameterJdbcTemplate db = societyJdbc.current();
        store.deleteDrafts(db, month);
        return month(society, db, month);
    }

    /** Another amount for one unit's draft, once or for the coming months too. */
    public BillResponse changeAmount(String billId, AmountRequest request) {
        CurrentSociety society = SocietyPermissions.requireMoney();
        BillRow changed = societyJdbc.inTransaction(db -> {
            BillRow bill = locked(db, billId);
            require(bill, "DRAFT", "Only a draft can be changed. Cancel this bill and make a new one");
            store.updateBill(db, bill.id(), "amount = :amount", new MapSqlParameterSource("amount", request.amount()));
            if (request.everyMonth()) {
                store.setUnitAmount(db, bill.unitPublicId(), request.amount());
            }
            return store.bill(db, billId, false).orElseThrow();
        });
        if (request.everyMonth()) {
            audit.record("BILL_UNIT_AMOUNT", "UNIT", changed.unitPublicId(),
                    changed.unitLabel() + ": " + BillingRules.rupees(request.amount()) + " every month");
        }
        return views.one(society, societyJdbc.current(), changed);
    }

    /** Sends every draft of the month to its unit. */
    public MonthResponse send(String period, LocalDate dueOn) {
        CurrentSociety society = SocietyPermissions.requireMoney();
        LocalDate today = BillingRules.today();
        YearMonth month = BillingRules.billMonth(period, today);
        if (dueOn != null && (dueOn.isBefore(today) || dueOn.isAfter(today.plusDays(60)))) {
            throw new IllegalArgumentException("The last day to pay is between today and 60 days from now");
        }
        record Sent(LocalDate dueOn, Set<String> drafts) {
        }
        Sent sent = societyJdbc.inTransaction(db -> {
            SettingsRow settings = store.settings(db, true);
            Set<String> drafts = store.bills(db, month.toString()).stream().filter(b -> b.status().equals("DRAFT"))
                    .map(BillRow::publicId).collect(Collectors.toSet());
            LocalDate due = dueOn != null ? dueOn : BillingRules.defaultDueOn(month, settings.payByDay(), today);
            if (drafts.isEmpty()) {
                throw conflict("There are no drafts for this month");
            }
            store.sendDrafts(db, month.toString(), due, settings.rule(), LocalDateTime.now());
            return new Sent(due, drafts);
        });
        NamedParameterJdbcTemplate db = societyJdbc.current();
        List<BillRow> bills = store.bills(db, month.toString()).stream()
                .filter(b -> sent.drafts().contains(b.publicId())).toList();
        audit.record("BILLS_SENT", "BILL", null, bills.size() + " bills for " + BillingRules.monthName(month.toString())
                + ", " + BillingRules.rupees(bills.stream().mapToLong(BillRow::amount).sum()) + ", pay by "
                + BillingRules.day(sent.dueOn()));
        tell(society, bills, b -> "Your " + BillingRules.what(b) + " bill for " + b.unitLabel() + " is "
                + BillingRules.rupees(b.amount()) + ". Pay by " + BillingRules.day(b.dueOn()) + ".");
        return month(society, db, month.toString());
    }

    /** An extra charge (parking, painting, a lost key) for some or all flats, sent at once. */
    public CountResponse extraCharge(ExtraChargeRequest request) {
        CurrentSociety society = SocietyPermissions.requireMoney();
        String title = GateRules.optional(request.title(), 60, "Name");
        if (title == null) {
            throw new IllegalArgumentException("Write what the charge is for");
        }
        LocalDate today = BillingRules.today();
        LocalDate due = request.dueOn() == null ? today.plusDays(10) : request.dueOn();
        if (due.isBefore(today) || due.isAfter(today.plusDays(180))) {
            throw new IllegalArgumentException("The last day to pay is between today and 180 days from now");
        }
        if (request.unitIds() != null && request.unitIds().isEmpty()) {
            throw new IllegalArgumentException("Choose at least one flat");
        }
        String period = YearMonth.from(today).toString();
        Set<String> made = Set.copyOf(societyJdbc.inTransaction(db -> {
            store.settings(db, true);
            return store.createExtra(db, period, title, request.amount(), due, request.unitIds(), LocalDateTime.now());
        }));
        if (made.isEmpty()) {
            throw conflict("These flats already have this charge this month");
        }
        List<BillRow> bills = store.bills(societyJdbc.current(), period).stream()
                .filter(b -> made.contains(b.publicId())).toList();
        audit.record("EXTRA_CHARGE", "BILL", null, title + ": " + BillingRules.rupees(request.amount()) + " for "
                + bills.size() + (bills.size() == 1 ? " flat" : " flats") + ", pay by " + BillingRules.day(due));
        tell(society, bills, b -> title + " for " + b.unitLabel() + ": " + BillingRules.rupees(b.amount()) + ". Pay by "
                + BillingRules.day(b.dueOn()) + ".");
        return new CountResponse(made.size());
    }

    // ----- unpaid bills of all months -----

    public DuesResponse dues() {
        CurrentSociety society = SocietyPermissions.requireMoney();
        NamedParameterJdbcTemplate db = societyJdbc.current();
        LocalDate today = BillingRules.today();
        Map<String, List<BillRow>> byFlat = store.open(db, null, false).stream()
                .collect(Collectors.groupingBy(BillRow::unitPublicId, LinkedHashMap::new, Collectors.toList()));
        long[] sums = new long[4];
        List<FlatDues> flats = new ArrayList<>();
        byFlat.forEach((unit, rows) -> {
            rows.forEach(b -> sums[ageGroup(b, today)] += due(b, today));
            flats.add(new FlatDues(unit, rows.get(0).unitLabel(), rows.stream().mapToInt(b -> due(b, today)).sum(),
                    (int) Math.max(0, ChronoUnit.DAYS.between(rows.get(0).dueOn(), today)), views.of(society, db, rows)));
        });
        flats.sort(Comparator.comparingInt(FlatDues::total).reversed().thenComparing(FlatDues::unitLabel));
        return new DuesResponse(sums[0] + sums[1] + sums[2] + sums[3], sums[0], sums[1], sums[2], sums[3], flats);
    }

    private static int due(BillRow b, LocalDate today) {
        return b.rest() + BillingRules.penalty(b, today);
    }

    /** 0 not late, 1 up to 30 days late, 2 up to 90, 3 more. */
    private static int ageGroup(BillRow b, LocalDate today) {
        long days = ChronoUnit.DAYS.between(b.dueOn(), today);
        return days <= 0 ? 0 : days <= 30 ? 1 : days <= 90 ? 2 : 3;
    }

    /** One message per flat with everything it owes; unit null = every flat with a late bill. At most once a day. */
    public int remindDues(String unitId) {
        CurrentSociety society = SocietyPermissions.requireMoney();
        LocalDate today = BillingRules.today();
        LocalDateTime now = LocalDateTime.now();
        List<List<BillRow>> flats = societyJdbc.inTransaction(db -> {
            List<List<BillRow>> free = new ArrayList<>(store.open(db, unitId, true).stream()
                    .collect(Collectors.groupingBy(BillRow::unitPublicId)).values());
            if (unitId != null && free.isEmpty()) {
                throw conflict("This flat has nothing to pay");
            }
            free.removeIf(rows -> rows.stream().anyMatch(b -> b.remindedAt() != null
                    && b.remindedAt().isAfter(now.minusHours(REMIND_AGAIN_HOURS)))
                    || unitId == null && rows.stream().noneMatch(b -> BillingRules.late(b, today)));
            if (unitId != null && free.isEmpty()) {
                throw conflict("This unit was already reminded today");
            }
            free.forEach(rows -> rows.forEach(b -> store.updateBill(db, b.id(),
                    "reminded_at = :now, updated_at = updated_at", new MapSqlParameterSource("now", now))));
            return free;
        });
        Map<String, List<BillRow>> byFlat = flats.stream()
                .collect(Collectors.toMap(rows -> rows.get(0).unitPublicId(), rows -> rows));
        tell(society, flats.stream().map(rows -> rows.get(0)).toList(), b -> {
            List<BillRow> rows = byFlat.get(b.unitPublicId());
            return "Reminder: " + BillingRules.rupees(rows.stream().mapToLong(x -> due(x, today)).sum()) + " for "
                    + b.unitLabel() + (rows.size() == 1 ? ", " + BillingRules.what(b) : ", " + rows.size() + " bills")
                    + (BillingRules.late(b, today) ? ", due since " : ", due on ") + BillingRules.day(b.dueOn()) + ".";
        });
        return flats.size();
    }

    // ----- one bill -----

    /** Reminds one unit, or every unit of the month that is late; each unit at most once a day. */
    public int remind(String billId, String period) {
        CurrentSociety society = SocietyPermissions.requireMoney();
        LocalDate today = BillingRules.today();
        LocalDateTime now = LocalDateTime.now();
        List<BillRow> reminded = societyJdbc.inTransaction(db -> {
            List<BillRow> wanted;
            if (billId != null) {
                BillRow bill = locked(db, billId);
                require(bill, "DUE", "This bill is not open");
                wanted = List.of(bill);
            } else {
                wanted = store.bills(db, BillingRules.month(period).toString()).stream()
                        .filter(b -> BillingRules.late(b, today)).toList();
            }
            List<BillRow> free = wanted.stream().filter(b -> b.remindedAt() == null
                    || b.remindedAt().isBefore(now.minusHours(REMIND_AGAIN_HOURS))).toList();
            if (billId != null && free.isEmpty()) {
                throw conflict("This unit was already reminded today");
            }
            free.forEach(b -> store.updateBill(db, b.id(), "reminded_at = :now, updated_at = updated_at",
                    new MapSqlParameterSource("now", now)));
            return free;
        });
        tell(society, reminded, b -> "Reminder: " + BillingRules.rupees((long) b.rest() + BillingRules.penalty(b, today))
                + " for " + b.unitLabel() + ", " + BillingRules.what(b) + ", "
                + (BillingRules.late(b, today) ? "was due on " : "is due on ") + BillingRules.day(b.dueOn()) + ".");
        return reminded.size();
    }

    /** A wrong bill: the unit no longer owes it and a new one can be made. */
    public BillResponse cancel(String billId, String reason) {
        return correct(billId, BillingRules.reason(reason), "status = 'CANCELLED', cancel_reason = :why",
                "BILL_CANCELLED", "was cancelled");
    }

    public BillResponse removePenalty(String billId, String reason) {
        return correct(billId, BillingRules.reason(reason), "penalty_removed_why = :why", "PENALTY_REMOVED",
                "no longer has a late penalty");
    }

    private BillResponse correct(String billId, String why, String set, String action, String what) {
        CurrentSociety society = SocietyPermissions.requireMoney();
        BillRow changed = societyJdbc.inTransaction(db -> {
            BillRow bill = locked(db, billId);
            require(bill, "DUE", "CHECK".equals(bill.status()) ? "A payment for this bill waits for you. Decide it first"
                    : "This bill is not open");
            if (bill.paidPart() > 0 && "BILL_CANCELLED".equals(action)) {
                throw conflict("A part of this bill is paid. Undo that payment first");
            }
            store.updateBill(db, bill.id(), set, new MapSqlParameterSource("why", why));
            return store.bill(db, billId, false).orElseThrow();
        });
        audit.record(action, "BILL", billId, changed.unitLabel() + ", " + BillingRules.what(changed)
                + ": " + why);
        tell(society, List.of(changed), b -> "Your " + BillingRules.what(b) + " bill for "
                + b.unitLabel() + " " + what + ": " + why);
        return views.one(society, societyJdbc.current(), changed);
    }

    // ----- helpers -----

    /** One message per bill to the owners and tenants of its unit. */
    void tell(CurrentSociety society, List<BillRow> bills, Function<BillRow, String> message) {
        if (bills.isEmpty()) {
            return;
        }
        Map<String, List<SocietyMembership>> people = membershipRepository
                .findInSocietyForUnits(society.societyId(), MembershipStatus.APPROVED,
                        bills.stream().map(BillRow::unitPublicId).collect(Collectors.toSet()))
                .stream().filter(m -> PAYERS.contains(m.getRole()))
                .collect(Collectors.groupingBy(SocietyMembership::getUnitPublicId));
        for (BillRow bill : bills) {
            Set<Long> users = people.getOrDefault(bill.unitPublicId(), List.of()).stream()
                    .map(m -> m.getUser().getUserId()).collect(Collectors.toSet());
            alerts.alertUsers(users, society.name() + ": maintenance bill", society.name() + ": " + message.apply(bill));
        }
    }

    private BillRow locked(NamedParameterJdbcTemplate db, String billId) {
        return store.bill(db, billId, true).orElseThrow(BillingService::notFound);
    }

    static void require(BillRow bill, String status, String message) {
        if (!bill.status().equals(status)) {
            throw conflict(message);
        }
    }

    static ResponseStatusException conflict(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT, message);
    }

    static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "Bill not found");
    }
}
