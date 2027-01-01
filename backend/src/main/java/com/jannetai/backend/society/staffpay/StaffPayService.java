package com.jannetai.backend.society.staffpay;

import com.jannetai.backend.society.SocietyContext.CurrentSociety;
import com.jannetai.backend.society.SocietyJdbc;
import com.jannetai.backend.society.SocietyPermissions;
import com.jannetai.backend.society.audit.SocietyAudit;
import com.jannetai.backend.society.billing.BillingStore;
import com.jannetai.backend.society.billing.BillingStore.ExpenseRow;
import com.jannetai.backend.society.billing.MoneyStore;
import com.jannetai.backend.society.billing.MoneyStore.PayRow;
import com.jannetai.backend.society.billing.MoneyStore.SalaryRow;
import com.jannetai.backend.society.entity.MembershipStatus;
import com.jannetai.backend.society.entity.SocietyRole;
import com.jannetai.backend.society.gate.GateRules;
import com.jannetai.backend.society.repository.SocietyMembershipRepository;
import com.jannetai.backend.society.staffpay.dto.StaffPayDtos.PayItem;
import com.jannetai.backend.society.staffpay.dto.StaffPayDtos.PayMonthRequest;
import com.jannetai.backend.society.staffpay.dto.StaffPayDtos.PayRequest;
import com.jannetai.backend.society.staffpay.dto.StaffPayDtos.StaffMember;
import com.jannetai.backend.society.staffpay.dto.StaffPayDtos.StaffMonth;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;

/**
 * Attendance of a month and the salary that follows from it. The money is paid by the society itself; this only works it
 * out and writes it down. The ledger gets one expense with the sum of all, without names.
 */
@Service
public class StaffPayService {

    private static final Set<SocietyRole> STAFF = Set.of(SocietyRole.GUARD, SocietyRole.WORKER, SocietyRole.MAINTENANCE);

    private final SocietyJdbc societyJdbc;
    private final MoneyStore money;
    private final BillingStore expenses;
    private final SocietyMembershipRepository membershipRepository;
    private final SocietyAudit audit;

    public StaffPayService(SocietyJdbc societyJdbc, MoneyStore money, BillingStore expenses,
                           SocietyMembershipRepository membershipRepository, SocietyAudit audit) {
        this.societyJdbc = societyJdbc;
        this.money = money;
        this.expenses = expenses;
        this.membershipRepository = membershipRepository;
        this.audit = audit;
    }

    /** One person while the month is put together. */
    private static final class Person {
        private String name;
        private String role;
        private boolean onDuty;
        private final Set<Integer> days = new TreeSet<>();
    }

    @Transactional(readOnly = true)
    public StaffMonth month(String period) {
        CurrentSociety society = SocietyPermissions.requireMoney();
        YearMonth month = monthOf(period);
        var db = societyJdbc.current();
        Map<Long, Person> people = new TreeMap<>();
        for (Object[] duty : money.dutyStarts(db, utc(month.atDay(1)), utc(month.plusMonths(1).atDay(1)))) {
            Person person = people.computeIfAbsent((Long) duty[0], id -> new Person());
            person.name = (String) duty[1];
            person.role = (String) duty[2];
            person.days.add(GateRules.indianDate((LocalDateTime) duty[3]).getDayOfMonth());
            person.onDuty |= (Boolean) duty[4];
        }
        // Everybody who works here now, also without a day in this month.
        membershipRepository.findInSociety(society.societyId(), MembershipStatus.APPROVED).stream()
                .filter(m -> STAFF.contains(m.getRole())).forEach(m -> {
                    Person person = people.computeIfAbsent(m.getUser().getUserId(), id -> new Person());
                    person.name = m.getUser().getFullName();
                    person.role = m.getRole().name();
                });
        Map<Long, SalaryRow> paid = money.salaries(db, month.toString());
        paid.values().forEach(s -> people.computeIfAbsent(s.userId(), id -> {
            Person person = new Person();
            person.name = s.personName();
            person.role = "WORKER";
            return person;
        }));
        Map<Long, PayRow> pays = money.pays(db);
        List<StaffMember> staff = new ArrayList<>();
        people.forEach((id, p) -> staff.add(member(id, p, pays.get(id), paid.get(id))));
        staff.sort(Comparator.comparing(StaffMember::role).thenComparing(StaffMember::name));
        return new StaffMonth(month.toString(), (int) staff.stream().filter(StaffMember::onDuty).count(),
                staff.stream().filter(s -> s.paidOn() == null).mapToLong(StaffMember::amount).sum(),
                staff.stream().filter(s -> s.paidOn() != null).mapToLong(StaffMember::amount).sum(), staff);
    }

    private static StaffMember member(long id, Person p, PayRow pay, SalaryRow paid) {
        List<Integer> worked = List.copyOf(p.days.stream().sorted().toList());
        if (paid != null) {
            return new StaffMember(id, p.name, p.role, p.onDuty, worked, paid.monthlyPay(), paid.baseDays(), paid.days(),
                    paid.amount(), paid.paidOn());
        }
        int days = pay == null ? worked.size() : Math.min(worked.size(), pay.baseDays());
        return new StaffMember(id, p.name, p.role, p.onDuty, worked, pay == null ? 0 : pay.monthlyPay(),
                pay == null ? 0 : pay.baseDays(), days, pay == null ? 0 : amount(pay, days), null);
    }

    /** The pay of the month divided by its working days, times the days to pay, in whole rupees. */
    static int amount(PayRow pay, int days) {
        return BigDecimal.valueOf((long) pay.monthlyPay() * days)
                .divide(BigDecimal.valueOf(pay.baseDays()), 0, RoundingMode.HALF_UP).intValueExact();
    }

    @Transactional(readOnly = true)
    public StaffMonth setPay(long staffId, PayRequest request) {
        CurrentSociety society = SocietyPermissions.requireAdmin();
        if (request.monthlyPay() == null || request.monthlyPay() < 1 || request.monthlyPay() > 1_000_000) {
            throw new IllegalArgumentException("Enter the pay of a month in whole rupees");
        }
        if (request.baseDays() == null || request.baseDays() < 1 || request.baseDays() > 31) {
            throw new IllegalArgumentException("Working days: 1 to 31");
        }
        StaffMember person = find(month(null), staffId);
        money.savePay(societyJdbc.current(), staffId, new PayRow(request.monthlyPay(), request.baseDays()), society.userId());
        audit.record("STAFF_PAY_SET", "STAFF", null, person.name());
        return month(null);
    }

    /** Writes the salaries down as paid today and adds one expense with their sum. */
    @Transactional(readOnly = true)
    public StaffMonth pay(PayMonthRequest request) {
        CurrentSociety society = SocietyPermissions.requireMoney();
        StaffMonth month = month(request.period());
        if (request.staff() == null || request.staff().isEmpty()) {
            throw new IllegalArgumentException("Choose at least one person");
        }
        LocalDate today = GateRules.indianDate(LocalDateTime.now());
        List<SalaryRow> rows = new ArrayList<>();
        Set<Long> seen = new HashSet<>();
        for (PayItem item : request.staff()) {
            StaffMember person = find(month, item.staffId());
            if (person.paidOn() != null || !seen.add(item.staffId())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, person.name() + " is already paid for this month");
            }
            if (person.monthlyPay() == 0) {
                throw new IllegalArgumentException("Enter the monthly pay of " + person.name() + " first");
            }
            int days = Objects.requireNonNullElse(item.days(), person.days());
            if (days < 1 || days > 31) {
                throw new IllegalArgumentException("Days to pay for " + person.name() + ": 1 to 31");
            }
            rows.add(new SalaryRow(item.staffId(), person.name(), days, person.baseDays(), person.monthlyPay(),
                    Math.max(1, amount(new PayRow(person.monthlyPay(), person.baseDays()), days)), today));
        }
        int sum = Math.toIntExact(rows.stream().mapToLong(SalaryRow::amount).sum());
        String title = "Salaries of " + YearMonth.parse(month.period())
                .format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH));
        String expenseId = UUID.randomUUID().toString();
        try {
            societyJdbc.inTransaction(db -> {
                rows.forEach(s -> money.insertSalary(db, month.period(), s, expenseId, society.userId()));
                expenses.insertExpense(db, new ExpenseRow(expenseId, title, sum, today, null, "SALARY", "SALARY"),
                        society.userId());
                return null;
            });
        } catch (DuplicateKeyException ex) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Somebody just paid one of them. Refresh and try again");
        }
        audit.record("SALARIES_PAID", "EXPENSE", expenseId, title + ": " + rows.size() + " people, Rs " + sum);
        return month(month.period());
    }

    private static StaffMember find(StaffMonth month, long staffId) {
        return month.staff().stream().filter(s -> s.staffId() == staffId).findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "This person does not work here"));
    }

    private static YearMonth monthOf(String period) {
        YearMonth now = YearMonth.from(GateRules.indianDate(LocalDateTime.now()));
        try {
            YearMonth month = period == null ? now : YearMonth.parse(period);
            if (!month.isAfter(now) && !month.isBefore(now.minusMonths(12))) {
                return month;
            }
        } catch (DateTimeException ex) {
            // answered below
        }
        throw new IllegalArgumentException("Choose this month or one of the last 12");
    }

    private static LocalDateTime utc(LocalDate indianDay) {
        return indianDay.atStartOfDay(GateRules.ZONE).withZoneSameInstant(ZoneOffset.UTC).toLocalDateTime();
    }
}
