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
import com.jannetai.backend.society.billing.LedgerService;
import com.jannetai.backend.society.billing.dto.BillingDtos.AmountRequest;
import com.jannetai.backend.society.billing.dto.BillingDtos.BillResponse;
import com.jannetai.backend.society.billing.dto.BillingDtos.BillingSettings;
import com.jannetai.backend.society.billing.dto.BillingDtos.MonthResponse;
import com.jannetai.backend.society.billing.dto.BillingDtos.MyBillResponse;
import com.jannetai.backend.society.billing.dto.BillingDtos.RecordPaymentRequest;
import com.jannetai.backend.society.dto.UpdateUnitRequest;
import com.jannetai.backend.society.entity.MembershipStatus;
import com.jannetai.backend.society.entity.SocietyMembership;
import com.jannetai.backend.society.entity.SocietyRole;
import com.jannetai.backend.society.gate.GateAccess;
import com.jannetai.backend.society.repository.SocietyMembershipRepository;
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
 * Bills, payments, expenses and the ledger (society migration V7) against a real society database. Same setup and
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
        ledger = new LedgerService(jdbc, store, mock(ProofMedia.class), audit, new BillingPdf(), files);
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
        verify(alerts).alertRoles(eq(1L), eq(Set.of(SocietyRole.SOCIETY_ADMIN)), eq(ADMIN), contains("UPI ID"),
                contains("demogreens@sbi"));
        enterAs(ASHA, SocietyRole.OWNER);
        assertStatus(() -> billing.settings(), HttpStatus.FORBIDDEN);
        assertStatus(() -> billing.month(null), HttpStatus.FORBIDDEN);
        assertStatus(() -> payments.pending(), HttpStatus.FORBIDDEN);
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
        verify(alerts).alertRoles(eq(1L), eq(Set.of(SocietyRole.SOCIETY_ADMIN)), eq(ASHA), anyString(), contains("A-101"));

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
        BillResponse paid = payments.record(billId, new RecordPaymentRequest("CASH", null, today.minusDays(20)));
        assertThat(paid.total()).as("paid in time, so no penalty").isEqualTo(2500);
        assertStatus(() -> payments.record(billId, new RecordPaymentRequest("CASH", null, null)), HttpStatus.CONFLICT);
        BillResponse open = payments.refuse(paid.paymentId(), "Wrong unit");
        assertThat(open.status()).isEqualTo("DUE");
        assertThat(open.total()).isEqualTo(2550);
        assertThatThrownBy(() -> payments.record(billId, new RecordPaymentRequest("UPI", "123", null)))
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
        payments.record(billId, new RecordPaymentRequest("BANK", "NEFT 42", null));
        String wrong = ledger.addExpense("Wrong", 1, null, null).expenseId();
        ledger.addExpense("Lift service", 900, today, null);
        ledger.removeExpense(wrong, "Typed twice");
        assertThatThrownBy(() -> ledger.addExpense("Lift", 0, null, null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ledger.addExpense("Lift", 5, today.plusDays(1), null)).isInstanceOf(IllegalArgumentException.class);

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
        assertStatus(() -> ledger.addExpense("x", 1, null, null), HttpStatus.FORBIDDEN);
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
}
