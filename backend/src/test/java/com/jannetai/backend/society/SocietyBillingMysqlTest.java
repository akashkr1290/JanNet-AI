package com.jannetai.backend.society;

import com.jannetai.backend.entity.User;
import com.jannetai.backend.repository.UserRepository;
import com.jannetai.backend.society.SocietyContext.CurrentSociety;
import com.jannetai.backend.society.audit.SocietyAudit;
import com.jannetai.backend.society.audit.SocietyRateLimiter;
import com.jannetai.backend.society.billing.BillPaymentService;
import com.jannetai.backend.society.billing.BillViews;
import com.jannetai.backend.society.billing.BillingFiles;
import com.jannetai.backend.society.billing.BillingJob;
import com.jannetai.backend.society.billing.BillingPdf;
import com.jannetai.backend.society.billing.BillingRules;
import com.jannetai.backend.society.billing.BillingService;
import com.jannetai.backend.society.billing.BillingStore;
import com.jannetai.backend.society.billing.ExpenseApprovals;
import com.jannetai.backend.society.billing.LedgerService;
import com.jannetai.backend.society.billing.MoneyStore;
import com.jannetai.backend.society.billing.dto.BillingDtos.AmountRequest;
import com.jannetai.backend.society.billing.dto.BillingDtos.BillResponse;
import com.jannetai.backend.society.billing.dto.BillingDtos.BillingSettings;
import com.jannetai.backend.society.billing.dto.BillingDtos.BudgetRequest;
import com.jannetai.backend.society.billing.dto.BillingDtos.ExtraChargeRequest;
import com.jannetai.backend.society.billing.dto.BillingDtos.IncomeRequest;
import com.jannetai.backend.society.billing.dto.BillingDtos.MonthResponse;
import com.jannetai.backend.society.billing.dto.BillingDtos.PlannedAmount;
import com.jannetai.backend.society.billing.dto.BillingDtos.MyBillResponse;
import com.jannetai.backend.society.billing.dto.BillingDtos.RecordPaymentRequest;
import com.jannetai.backend.society.dto.UpdateUnitRequest;
import com.jannetai.backend.society.entity.MembershipStatus;
import com.jannetai.backend.society.entity.SocietyMembership;
import com.jannetai.backend.society.entity.SocietyRole;
import com.jannetai.backend.society.gate.GateAccess;
import com.jannetai.backend.society.repository.SocietyMembershipRepository;
import com.jannetai.backend.society.staffpay.StaffPayService;
import com.jannetai.backend.society.staffpay.dto.StaffPayDtos;
import com.jannetai.backend.society.workforce.WorkforceStore;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Bills, payments, expenses and the ledger (society migrations V7 and V12) against a real society database. Same setup and
 * skip rule as SocietyIsolationTest.
 */
class SocietyBillingMysqlTest {

    private static final long ADMIN = 1L;
    private static final long ASHA = 7L;
    private static final long RAVI = 8L;

    private SocietyProvisioner provisioner;
    private SocietyDataSourceRegistry registry;
    private SocietyJdbc jdbc;
    private NamedParameterJdbcTemplate db;
    private String dbName;
    private final BillingStore store = new BillingStore();
    private final MoneyStore money = new MoneyStore();
    private final SocietyMembershipRepository memberships = mock(SocietyMembershipRepository.class);
    private final UserRepository users = mock(UserRepository.class);
    private final SocietyAlerts alerts = mock(SocietyAlerts.class);
    private final SocietyAudit audit = mock(SocietyAudit.class);
    private final LocalDate today = BillingRules.today();
    private final String month = YearMonth.from(today).toString();
    private String unitA;
    private String unitB;
    private BillingService billing;
    private BillPaymentService payments;
    private LedgerService ledger;

    @BeforeEach
    void setUp() {
        String user = System.getenv("SOCIETY_PROVISIONER_USERNAME");
        assumeTrue(user != null && !user.isBlank(),
                "SOCIETY_PROVISIONER_USERNAME not set: society MySQL test skipped");
        SocietyProperties properties = new SocietyProperties();
        properties.setDbHost(env("DB_HOST", "localhost"));
        properties.setDbPort(Integer.parseInt(env("DB_PORT", "3306")));
        properties.setProvisionerUsername(user);
        properties.setProvisionerPassword(env("SOCIETY_PROVISIONER_PASSWORD", ""));
        properties.setCredentialSecret("test-only-society-credential-secret-32-bytes-plus");
        SocietyCredentials credentials = new SocietyCredentials(properties);
        provisioner = new SocietyProvisioner(properties, credentials);
        registry = new SocietyDataSourceRegistry(properties, credentials);
        jdbc = new SocietyJdbc(registry);
        dbName = SocietyNames.dbNameFor("it_b_" + UUID.randomUUID().toString().replace("-", "").substring(0, 8));
        provisioner.provisionNew(dbName);
        db = jdbc.forDatabase(dbName);
        unitA = unit("A-101");
        unitB = unit("A-102");
        SocietyMembership asha = resident(ASHA, unitA, "A-101");
        SocietyMembership ravi = resident(RAVI, unitB, "A-102");
        when(memberships.findForUserInSociety(ASHA, 1L, MembershipStatus.APPROVED)).thenReturn(List.of(asha));
        when(memberships.findForUserInSociety(RAVI, 1L, MembershipStatus.APPROVED)).thenReturn(List.of(ravi));
        when(memberships.findInSocietyForUnits(eq(1L), eq(MembershipStatus.APPROVED), anyCollection()))
                .thenReturn(List.of(asha, ravi));
        BillViews views = new BillViews(store);
        BillingFiles files = new BillingFiles();
        billing = new BillingService(jdbc, store, views, memberships, alerts, audit);
        payments = new BillPaymentService(jdbc, store, views, billing, new GateAccess(memberships, users), alerts, audit,
                mock(SocietyRateLimiter.class), new BillingPdf(), files);
        ledger = new LedgerService(jdbc, store, money, mock(ProofMedia.class), audit, new BillingPdf(), files,
                new ExpenseApprovals(jdbc, store, new WorkforceStore(), memberships, new GateAccess(memberships, users),
                        mock(ProofMedia.class), alerts, audit));
    }

    @AfterEach
    void tearDown() {
        SocietyContext.clear();
        if (registry != null) {
            registry.destroy();
        }
        if (provisioner != null) {
            provisioner.dropForTests(dbName);
        }
    }

    private static String env(String name, String fallback) {
        String value = System.getenv(name);
        return value == null || value.isBlank() ? fallback : value;
    }

    private String unit(String label) {
        String id = UUID.randomUUID().toString();
        db.update("INSERT INTO units (public_id, label, unit_type) VALUES (:id, :label, 'FLAT')",
                new MapSqlParameterSource("id", id).addValue("label", label));
        return id;
    }

    private static SocietyMembership resident(long userId, String unit, String label) {
        return SocietyMembership.builder().publicId("m-" + userId).role(SocietyRole.OWNER)
                .status(MembershipStatus.APPROVED).unitPublicId(unit).unitLabel(label)
                .user(User.builder().userId(userId).fullName("Person " + userId).build()).build();
    }

    private void enterAs(long userId, SocietyRole... roles) {
        SocietyContext.set(new CurrentSociety(1L, "s", "Demo Greens", dbName, userId, Set.of(roles)));
    }

    private void asAdmin() {
        enterAs(ADMIN, SocietyRole.SOCIETY_ADMIN);
    }

    private static BillingSettings settings(int amount, String penaltyKind, String upiId) {
        return new BillingSettings(false, 1, 10, amount, penaltyKind, 50, new BigDecimal("1.5"), 5, upiId);
    }

    private static void assertStatus(Runnable call, HttpStatus status) {
        assertThatThrownBy(call::run).isInstanceOfSatisfying(ResponseStatusException.class,
                e -> assertThat(e.getStatusCode()).isEqualTo(status));
    }

    private static BillResponse of(MonthResponse month, String unitLabel) {
        return month.bills().stream().filter(b -> b.unitLabel().equals(unitLabel) && !b.status().equals("CANCELLED"))
                .findFirst().orElseThrow();
    }

    /** Both units have a sent bill of 2500, due today, 50 rupees a month after 5 days. */
    private MonthResponse sent() {
        asAdmin();
        billing.saveSettings(settings(2500, "FIXED", "demogreens@sbi"));
        billing.createDrafts(month);
        return billing.send(month, today);
    }

    /** Moves the last day to pay into the past. */
    private void dueDaysAgo(int days) {
        db.update("UPDATE bills SET due_on = :d", Map.of("d", today.minusDays(days)));
    }

    @Test
    void settingsAreCheckedSavedAndAnotherUpiIdIsAnnounced() {
        asAdmin();
        assertThat(billing.settings().unitAmount()).isZero();
        assertThatThrownBy(() -> billing.saveSettings(settings(40, "FIXED", null))).hasMessageContaining("penalty");
        assertThatThrownBy(() -> billing.saveSettings(settings(2500, "NONE", "not a upi id"))).hasMessageContaining("UPI ID");
        BillingSettings saved = billing.saveSettings(settings(2500, "PERCENT", "demogreens@sbi"));
        assertThat(saved.penaltyPercent()).isEqualByComparingTo("1.5");
        assertThat(saved.penaltyAmount()).isZero();
        assertThat(billing.settings()).isEqualTo(saved);
        verify(alerts).alertRoles(eq(1L), eq(SocietyRole.TEAM), eq(ADMIN), contains("UPI ID"),
                contains("demogreens@sbi"));
        enterAs(ASHA, SocietyRole.OWNER);
        assertStatus(() -> billing.settings(), HttpStatus.FORBIDDEN);
        assertStatus(() -> billing.month(null), HttpStatus.FORBIDDEN);
        assertStatus(() -> payments.pending(), HttpStatus.FORBIDDEN);
    }

    @Test
    void theTreasurerWorksWithTheMoneyButNotWithTheUpiId() {
        asAdmin();
        billing.saveSettings(settings(2500, "FIXED", "demogreens@sbi"));
        enterAs(RAVI, SocietyRole.TREASURER);
        billing.saveSettings(settings(2600, "FIXED", "demogreens@sbi"));
        assertStatus(() -> billing.saveSettings(settings(2600, "FIXED", "other@sbi")), HttpStatus.FORBIDDEN);
        billing.createDrafts(month);
        assertThat(billing.send(month, today).billed()).isEqualTo(5200);
        enterAs(RAVI, SocietyRole.COMMITTEE);
        assertThat(ledger.budget(null).planned()).isZero();
        assertStatus(() -> billing.dues(), HttpStatus.FORBIDDEN);
        assertStatus(() -> ledger.addExpense("x", 1, null, null, null), HttpStatus.FORBIDDEN);
    }

    @Test
    void draftsStayWithTheAdminUntilTheyAreSent() {
        asAdmin();
        assertStatus(() -> billing.createDrafts(month), HttpStatus.CONFLICT); // no amount yet
        billing.saveSettings(settings(2500, "NONE", null));
        MonthResponse drafts = billing.createDrafts(month);
        assertThat(drafts.drafts()).isEqualTo(2);
        assertThat(drafts.billedCount()).isZero();
        billing.changeAmount(of(drafts, "A-102").billId(), new AmountRequest(3200, true));
        assertThat(billing.createDrafts(month).drafts()).as("not made twice").isEqualTo(2);
        enterAs(ASHA, SocietyRole.OWNER);
        assertThat(payments.mine()).isEmpty();
        verify(alerts, never()).alertUsers(anyCollection(), anyString(), anyString());

        asAdmin();
        MonthResponse sent = billing.send(month, null);
        assertThat(sent.billed()).isEqualTo(5700);
        assertThat(sent.stillDueCount()).isEqualTo(2);
        assertThat(of(sent, "A-101").dueOn()).isAfterOrEqualTo(today);
        verify(alerts).alertUsers(eq(Set.of(ASHA)), anyString(), contains("Rs 2,500"));
        verify(alerts).alertUsers(eq(Set.of(RAVI)), anyString(), contains("Rs 3,200"));
        assertStatus(() -> billing.send(month, null), HttpStatus.CONFLICT);
        assertStatus(() -> billing.createDrafts(month), HttpStatus.CONFLICT);
        assertStatus(() -> billing.changeAmount(of(sent, "A-101").billId(), new AmountRequest(1, false)), HttpStatus.CONFLICT);

        String next = YearMonth.from(today).plusMonths(1).toString();
        assertThat(of(billing.createDrafts(next), "A-102").amount()).as("kept for the next months").isEqualTo(3200);
        assertThat(billing.deleteDrafts(next).bills()).isEmpty();
    }

    @Test
    void aResidentPaysAndTheAdminConfirms() {
        String billId = of(sent(), "A-101").billId();
        dueDaysAgo(8);
        enterAs(ASHA, SocietyRole.OWNER);
        List<MyBillResponse> mine = payments.mine();
        assertThat(mine).hasSize(1);
        assertThat(mine.get(0).bill().total()).as("with the late penalty").isEqualTo(2550);
        assertThat(mine.get(0).bill().late()).isTrue();
        assertThat(mine.get(0).upiLink()).contains("am=2550.00", "pa=demogreens%40sbi");

        payments.pay(billId, "612345678901", null);
        assertThat(payments.mine().get(0).bill().status()).isEqualTo("CHECK");
        assertThat(payments.mine().get(0).upiLink()).isNull();
        assertStatus(() -> payments.pay(billId, "612345678902", null), HttpStatus.CONFLICT);
        assertStatus(() -> payments.receipt(billId), HttpStatus.CONFLICT);
        verify(alerts).alertRoles(eq(1L), eq(SocietyRole.MONEY), eq(ASHA), anyString(), contains("A-101"));

        asAdmin();
        var waiting = payments.pending();
        assertThat(waiting).hasSize(1);
        assertThat(waiting.get(0).bill().reference()).isEqualTo("612345678901");
        BillResponse paid = payments.confirm(waiting.get(0).bill().paymentId());
        assertThat(paid.status()).isEqualTo("PAID");
        assertThat(paid.receiptNo()).isEqualTo("R-000001");
        assertStatus(() -> payments.confirm(paid.paymentId()), HttpStatus.CONFLICT);
        MonthResponse after = billing.month(month);
        assertThat(after.received()).isEqualTo(2550);
        assertThat(after.stillDue()).isEqualTo(2500);

        enterAs(ASHA, SocietyRole.OWNER);
        assertThat(payments.receipt(billId).url()).startsWith("/api/v1/public/society-files/");
        enterAs(RAVI, SocietyRole.OWNER);
        assertStatus(() -> payments.receipt(billId), HttpStatus.NOT_FOUND);
    }

    @Test
    void onlyTheOwnUnitCanPayAndAUtrNumberWorksOnce() {
        MonthResponse sent = sent();
        String a = of(sent, "A-101").billId();
        String b = of(sent, "A-102").billId();
        enterAs(RAVI, SocietyRole.OWNER);
        assertStatus(() -> payments.pay(a, "612345678901", null), HttpStatus.NOT_FOUND);
        payments.pay(b, "612345678901", null);
        enterAs(ASHA, SocietyRole.OWNER);
        assertStatus(() -> payments.pay(a, "612345678901", null), HttpStatus.CONFLICT);

        asAdmin();
        String paymentId = payments.pending().get(0).bill().paymentId();
        assertThatThrownBy(() -> payments.refuse(paymentId, " ")).hasMessageContaining("reason");
        assertThat(payments.refuse(paymentId, "No such payment in the account").status()).isEqualTo("DUE");
        enterAs(RAVI, SocietyRole.OWNER);
        assertThat(payments.mine().get(0).bill().refuseReason()).isEqualTo("No such payment in the account");
        enterAs(ASHA, SocietyRole.OWNER);
        assertThat(payments.pay(a, "612345678901", null).bill().status()).as("free again after the refusal").isEqualTo("CHECK");
    }

    @Test
    void theAdminEntersCashAndCanTakeAWrongPaymentBack() {
        String billId = of(sent(), "A-101").billId();
        dueDaysAgo(20);
        BillResponse paid = payments.record(billId, new RecordPaymentRequest("CASH", null, today.minusDays(20), null));
        assertThat(paid.total()).as("paid in time, so no penalty").isEqualTo(2500);
        assertStatus(() -> payments.record(billId, new RecordPaymentRequest("CASH", null, null, null)), HttpStatus.CONFLICT);
        BillResponse open = payments.refuse(paid.paymentId(), "Wrong unit");
        assertThat(open.status()).isEqualTo("DUE");
        assertThat(open.total()).isEqualTo(2550);
        assertThatThrownBy(() -> payments.record(billId, new RecordPaymentRequest("UPI", "123", null, null)))
                .hasMessageContaining("12 digits");
    }

    @Test
    void remindersPenaltyAndCancellation() {
        MonthResponse sent = sent();
        String a = of(sent, "A-101").billId();
        String b = of(sent, "A-102").billId();
        assertThat(billing.remind(null, month)).as("nobody is late yet").isZero();
        dueDaysAgo(8);
        assertThat(billing.remind(a, null)).isEqualTo(1);
        assertStatus(() -> billing.remind(a, null), HttpStatus.CONFLICT);
        assertThat(billing.remind(null, month)).as("only the other unit").isEqualTo(1);

        BillResponse without = billing.removePenalty(a, "Bank holiday");
        assertThat(without.total()).isEqualTo(2500);
        assertThat(without.penaltyRemovedWhy()).isEqualTo("Bank holiday");
        assertThat(billing.cancel(b, "Unit was sold").status()).isEqualTo("CANCELLED");
        assertThat(billing.month(month).billedCount()).isEqualTo(1);
        assertThat(billing.createDrafts(month).drafts()).as("a new bill can be made").isEqualTo(1);
        verify(audit).record(eq("BILL_CANCELLED"), eq("BILL"), eq(b), contains("Unit was sold"));
    }

    @Test
    void residentsReadTheLedgerWithoutNamesOfUnits() {
        String billId = of(sent(), "A-101").billId();
        payments.record(billId, new RecordPaymentRequest("BANK", "NEFT 42", null, null));
        String wrong = ledger.addExpense("Wrong", 1, null, null, null).expenseId();
        ledger.addExpense("Lift service", 900, today, null, null);
        ledger.removeExpense(wrong, "Typed twice");
        assertThatThrownBy(() -> ledger.addExpense("Lift", 0, null, null, null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ledger.addExpense("Lift", 5, today.plusDays(1), null, null)).isInstanceOf(IllegalArgumentException.class);

        enterAs(RAVI, SocietyRole.TENANT);
        var seen = ledger.ledger(null);
        assertThat(seen.moneyIn()).isEqualTo(2500);
        assertThat(seen.moneyOut()).isEqualTo(900);
        assertThat(seen.left()).isEqualTo(1600);
        assertThat(seen.billsPaid()).isEqualTo(1);
        assertThat(seen.billsSent()).isEqualTo(2);
        assertThat(seen.expenses()).hasSize(1);
        assertThat(seen.toString()).doesNotContain("A-101", "A-102");
        assertThat(ledger.ledgerPdf(month).url()).isNotBlank();
        assertStatus(() -> ledger.addExpense("x", 1, null, null, null), HttpStatus.FORBIDDEN);
        assertStatus(() -> ledger.removeExpense(wrong, "x"), HttpStatus.FORBIDDEN);
        enterAs(9L, SocietyRole.GUARD);
        assertStatus(() -> ledger.ledger(null), HttpStatus.FORBIDDEN);
    }

    @Test
    void monthlyDraftsAreMadeOnceFromTheChosenDay() {
        asAdmin();
        billing.saveSettings(new BillingSettings(true, 5, 10, 2500, "NONE", 0, BigDecimal.ZERO, 5, null));
        BillingJob job = new BillingJob(null, null, jdbc, store, alerts);
        assertThat(job.run(dbName, LocalDate.of(2027, 3, 4))).isZero();
        assertThat(job.run(dbName, LocalDate.of(2027, 3, 5))).isEqualTo(2);
        store.deleteDrafts(db, "2027-03");
        assertThat(job.run(dbName, LocalDate.of(2027, 3, 6))).as("deleted drafts do not come back").isZero();
        assertThat(job.run(dbName, LocalDate.of(2027, 4, 28))).isEqualTo(2);
    }

    @Test
    void aUnitWithAnUnpaidBillStaysAndARenamedUnitKeepsItsBills() {
        String billId = of(sent(), "A-101").billId();
        SocietyStructureService structure = new SocietyStructureService(jdbc, memberships, audit);
        assertStatus(() -> structure.deleteUnit(unitA), HttpStatus.CONFLICT);
        structure.updateUnit(unitA, new UpdateUnitRequest(null, "A-111", "FLAT", 1));
        assertThat(of(billing.month(month), "A-111").billId()).isEqualTo(billId);
        billing.cancel(billId, "Unit is gone");
        structure.deleteUnit(unitA);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM units", Map.of(), Integer.class)).isEqualTo(1);
        verify(alerts, atLeastOnce()).alertUsers(any(), anyString(), anyString());
        verify(memberships).changeUnitLabel(anyLong(), eq(unitA), eq("A-111"));
    }

    @Test
    void aPartPaymentLeavesTheRestDueAndCanBeUndone() {
        String billId = of(sent(), "A-101").billId();
        dueDaysAgo(10); // 50 rupees penalty
        assertThatThrownBy(() -> payments.record(billId, new RecordPaymentRequest("CASH", null, null, 2600)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> payments.record(billId, new RecordPaymentRequest("CASH", null, null, 2500)))
                .as("all of the bill but not the penalty").hasMessageContaining("penalty");
        BillResponse rest = payments.record(billId, new RecordPaymentRequest("CASH", null, null, 1000));
        assertThat(rest.status()).isEqualTo("DUE");
        assertThat(rest.paidPart()).isEqualTo(1000);
        assertThat(rest.total()).isEqualTo(1550);
        assertThat(billing.month(month).received()).isEqualTo(1000);
        assertThat(billing.month(month).stillDue()).isEqualTo(4000);
        assertStatus(() -> billing.cancel(billId, "x"), HttpStatus.CONFLICT);

        BillResponse paid = payments.record(billId, new RecordPaymentRequest("BANK", null, null, 1550));
        assertThat(paid.status()).isEqualTo("PAID");
        assertThat(paid.total()).isEqualTo(2550);
        assertThat(paid.receiptNo()).isNotNull();
        assertThat(ledger.ledger(month).moneyIn()).isEqualTo(2550);
        assertThat(payments.receipt(billId).url()).isNotBlank();

        var all = payments.payments(billId);
        assertThat(all).extracting(x -> x.part()).containsExactly(false, true);
        assertStatus(() -> payments.refuse(all.get(1).paymentId(), "wrong"), HttpStatus.CONFLICT);
        assertThat(payments.refuse(all.get(0).paymentId(), "wrong").total()).isEqualTo(1550);
        BillResponse open = payments.refuse(all.get(1).paymentId(), "wrong flat");
        assertThat(open.paidPart()).isZero();
        assertThat(open.total()).isEqualTo(2550);
    }

    @Test
    void anExtraChargeIsItsOwnBillAndDuesAddUpByFlat() {
        sent();
        assertThat(billing.extraCharge(new ExtraChargeRequest("Lost gate card", 300, null, List.of(unitA))).count()).isEqualTo(1);
        assertStatus(() -> billing.extraCharge(new ExtraChargeRequest("lost gate CARD", 300, null, List.of(unitA))), HttpStatus.CONFLICT);
        assertThat(billing.extraCharge(new ExtraChargeRequest("Painting", 1000, today.plusDays(30), null)).count()).isEqualTo(2);
        assertThatThrownBy(() -> billing.extraCharge(new ExtraChargeRequest("Painting 2", 1000, null, List.of()))).isInstanceOf(IllegalArgumentException.class);
        assertStatus(() -> billing.createDrafts(month), HttpStatus.CONFLICT);
        verify(alerts).alertUsers(eq(Set.of(ASHA)), anyString(), contains("Lost gate card for A-101: Rs 300"));

        db.update("UPDATE bills SET due_on = :d WHERE title IS NULL", Map.of("d", today.minusDays(40)));
        var dues = billing.dues();
        // 2500 + 2 x 50 penalty for both, 300 for one, 1000 for both
        assertThat(dues.total()).isEqualTo(7500);
        assertThat(dues.upTo90()).isEqualTo(5200);
        assertThat(dues.notLate()).isEqualTo(2300);
        assertThat(dues.flats()).extracting(f -> f.unitLabel()).containsExactly("A-101", "A-102");
        assertThat(dues.flats().get(0).daysLate()).isEqualTo(40);
        assertThat(dues.flats().get(0).bills()).extracting(b -> b.title()).containsExactly(null, "Lost gate card", "Painting");
        assertThat(billing.remindDues(unitA)).isEqualTo(1);
        verify(alerts).alertUsers(eq(Set.of(ASHA)), anyString(), contains("Rs 3,900 for A-101, 3 bills"));
        assertStatus(() -> billing.remindDues(unitA), HttpStatus.CONFLICT);
        assertThat(billing.remindDues(null)).as("A-101 was reminded today").isEqualTo(1);

        enterAs(ASHA, SocietyRole.OWNER);
        assertThat(payments.mine()).hasSize(3);
        assertThat(ledger.ledger(null).billsSent()).as("only maintenance bills").isEqualTo(2);
        assertStatus(() -> billing.dues(), HttpStatus.FORBIDDEN);
    }

    @Test
    void otherIncomeAndTheBudget() {
        asAdmin();
        var income = ledger.addIncome(new IncomeRequest("Tower rent", 12000, today));
        ledger.addExpense("Lift service", 900, today, "LIFT", null);
        ledger.addExpense("Old bulb", 100, today, null, null);
        assertThatThrownBy(() -> ledger.addExpense("x", 100, today, "CAR", null)).isInstanceOf(IllegalArgumentException.class);
        assertThat(ledger.ledger(null).left()).isEqualTo(11000);
        assertThat(ledger.ledger(null).otherIncome()).extracting(i -> i.title()).containsExactly("Tower rent");
        int year = today.getYear() - (today.getMonthValue() < 4 ? 1 : 0);
        ledger.saveBudget(new BudgetRequest(year, List.of(new PlannedAmount("LIFT", 5000), new PlannedAmount("WATER", 800))));
        var budget = ledger.saveBudget(new BudgetRequest(year, List.of(new PlannedAmount("WATER", 0))));
        assertThat(budget.planned()).isEqualTo(5000);
        assertThat(budget.spent()).isEqualTo(1000);
        assertThat(budget.lines()).filteredOn(l -> l.category().equals("LIFT")).allMatch(l -> l.spent() == 900 && l.planned() == 5000);
        ledger.removeIncome(income.incomeId(), "Twice");
        assertThat(ledger.ledger(null).moneyIn()).isZero();
        enterAs(ASHA, SocietyRole.OWNER);
        assertStatus(() -> ledger.budget(null), HttpStatus.FORBIDDEN);
        assertStatus(() -> ledger.addIncome(new IncomeRequest("x", 1, null)), HttpStatus.FORBIDDEN);
    }

    @Test
    void salariesComeFromTheAttendanceAndTheLedgerHasNoNames() {
        SocietyMembership guard = SocietyMembership.builder().publicId("g").role(SocietyRole.GUARD).status(MembershipStatus.APPROVED)
                .user(User.builder().userId(20L).fullName("Raju").build()).build();
        SocietyMembership plumber = SocietyMembership.builder().publicId("w").role(SocietyRole.WORKER).status(MembershipStatus.APPROVED)
                .user(User.builder().userId(21L).fullName("Imran").build()).build();
        when(memberships.findInSociety(1L, MembershipStatus.APPROVED)).thenReturn(List.of(guard, plumber));
        YearMonth last = YearMonth.from(today).minusMonths(1);
        // 30 minutes after midnight in India is still the day before in UTC; twice on one day counts once
        for (String at : List.of(last.atDay(2) + " 19:00:00", last.atDay(3) + " 10:00:00", last.atDay(5) + " 10:00:00")) {
            db.update("INSERT INTO staff_duty (public_id, user_id, membership_public_id, person_name, role, started_at, started_via, "
                    + "ended_at) VALUES (UUID(), 20, 'g', 'Raju', 'GUARD', :at, 'SELF', DATE_ADD(:at, INTERVAL 1 HOUR))", Map.of("at", at));
        }
        StaffPayService staff = new StaffPayService(jdbc, money, store, memberships, audit);
        asAdmin();
        staff.setPay(20L, new StaffPayDtos.PayRequest(13000, 26));
        assertThatThrownBy(() -> staff.setPay(20L, new StaffPayDtos.PayRequest(0, 26))).isInstanceOf(IllegalArgumentException.class);
        assertStatus(() -> staff.setPay(99L, new StaffPayDtos.PayRequest(1, 26)), HttpStatus.NOT_FOUND);
        var month = staff.month(last.toString());
        assertThat(month.staff()).hasSize(2);
        var raju = month.staff().stream().filter(x -> x.staffId() == 20L).findFirst().orElseThrow();
        assertThat(raju.workedDays()).containsExactly(3, 5);
        assertThat(raju.amount()).isEqualTo(1000);
        assertThatThrownBy(() -> staff.pay(new StaffPayDtos.PayMonthRequest(last.toString(), List.of(new StaffPayDtos.PayItem(21L, 3)))))
                .hasMessageContaining("monthly pay");

        var paid = staff.pay(new StaffPayDtos.PayMonthRequest(last.toString(), List.of(new StaffPayDtos.PayItem(20L, 4))));
        assertThat(paid.paid()).isEqualTo(2000);
        assertStatus(() -> staff.pay(new StaffPayDtos.PayMonthRequest(last.toString(), List.of(new StaffPayDtos.PayItem(20L, 4)))),
                HttpStatus.CONFLICT);
        staff.setPay(20L, new StaffPayDtos.PayRequest(20000, 26));
        assertThat(staff.month(last.toString()).paid()).as("a later raise does not change it").isEqualTo(2000);
        var expense = ledger.ledger(null).expenses().get(0);
        assertThat(expense.title()).startsWith("Salaries of ").doesNotContain("Raju");
        assertThat(expense.category()).isEqualTo("SALARY");
        ledger.removeExpense(expense.expenseId(), "Wrong days");
        assertThat(staff.month(last.toString()).paid()).isZero();
        enterAs(20L, SocietyRole.GUARD);
        assertStatus(() -> staff.month(null), HttpStatus.FORBIDDEN);
    }
}
