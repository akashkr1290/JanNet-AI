package com.jannetai.backend.society;

import com.jannetai.backend.client.ai.AiServiceClient;
import com.jannetai.backend.entity.User;
import com.jannetai.backend.repository.UserRepository;
import com.jannetai.backend.society.SocietyContext.CurrentSociety;
import com.jannetai.backend.society.audit.SocietyAudit;
import com.jannetai.backend.society.audit.SocietyRateLimiter;
import com.jannetai.backend.society.billing.BillingFiles;
import com.jannetai.backend.society.billing.BillingPdf;
import com.jannetai.backend.society.billing.BillingStore;
import com.jannetai.backend.society.billing.ExpenseApprovals;
import com.jannetai.backend.society.billing.LedgerService;
import com.jannetai.backend.society.billing.MoneyStore;
import com.jannetai.backend.society.billing.dto.BillingDtos.ApprovalDecision;
import com.jannetai.backend.society.billing.dto.BillingDtos.IncomeRequest;
import com.jannetai.backend.society.community.CommunityService;
import com.jannetai.backend.society.community.CommunityStore;
import com.jannetai.backend.society.community.NoticeService;
import com.jannetai.backend.society.community.dto.CommunityDtos.PostResponse;
import com.jannetai.backend.society.entity.MembershipStatus;
import com.jannetai.backend.society.entity.SocietyMembership;
import com.jannetai.backend.society.entity.SocietyRole;
import com.jannetai.backend.society.gate.GateAccess;
import com.jannetai.backend.society.gate.GateRules;
import com.jannetai.backend.society.office.DocumentService;
import com.jannetai.backend.society.office.MachineService;
import com.jannetai.backend.society.office.MeetingService;
import com.jannetai.backend.society.office.OfficeFiles;
import com.jannetai.backend.society.office.ReportService;
import com.jannetai.backend.society.office.dto.OfficeDtos.MachineRequest;
import com.jannetai.backend.society.office.dto.OfficeDtos.MeetingRequest;
import com.jannetai.backend.society.office.dto.OfficeDtos.MeetingResponse;
import com.jannetai.backend.society.office.dto.OfficeDtos.ServiceRequest;
import com.jannetai.backend.society.office.dto.OfficeDtos.StopRequest;
import com.jannetai.backend.society.repository.SocietyMembershipRepository;
import com.jannetai.backend.society.staffpay.StaffPayService;
import com.jannetai.backend.society.workforce.WorkforceStore;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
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
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** Machines, notices, documents, meetings, reports and the second yes, on a real society database (V13). */
class SocietyOfficeMysqlTest {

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
    private final LocalDate today = GateRules.indianDate(LocalDateTime.now());
    private String unitA;
    private String unitB;
    private static final long TREASURER = 30L;
    private final WorkforceStore settings = new WorkforceStore();
    private final OfficeFiles files = mock(OfficeFiles.class);
    private ExpenseApprovals approvals;
    private LedgerService ledger;
    private CommunityService board;
    private NoticeService notices;
    private MachineService machines;
    private DocumentService documents;
    private MeetingService meetings;
    private ReportService reports;
    private BillingFiles downloads;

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
        dbName = SocietyNames.dbNameFor("it_o_" + UUID.randomUUID().toString().replace("-", "").substring(0, 8));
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
        when(users.findById(anyLong())).thenAnswer(inv -> Optional.of(User.builder().userId(inv.getArgument(0))
                .fullName("Person " + inv.getArgument(0)).build()));
        SocietyMembership guard = staff(20L, SocietyRole.GUARD);
        SocietyMembership treasurer = staff(TREASURER, SocietyRole.TREASURER);
        when(memberships.findInSociety(1L, MembershipStatus.APPROVED))
                .thenReturn(List.of(staff(ADMIN, SocietyRole.SOCIETY_ADMIN), asha, ravi, guard, treasurer));
        GateAccess access = new GateAccess(memberships, users);
        BillingFiles billingFiles = new BillingFiles();
        approvals = new ExpenseApprovals(jdbc, store, settings, memberships, access, mock(ProofMedia.class), alerts, audit);
        ledger = new LedgerService(jdbc, store, money, mock(ProofMedia.class), audit, new BillingPdf(), billingFiles, approvals);
        when(files.store(any(), anyString())).thenReturn(new OfficeFiles.Stored("key", true));
        when(files.url("key")).thenReturn("https://file");
        CommunityStore posts = new CommunityStore();
        board = new CommunityService(jdbc, posts, access, mock(AiServiceClient.class), alerts, audit,
                mock(SocietyRateLimiter.class), settings);
        notices = new NoticeService(jdbc, posts, board, access, memberships, files, alerts, audit);
        machines = new MachineService(jdbc, ledger, memberships, alerts, audit);
        documents = new DocumentService(jdbc, files, alerts, audit);
        meetings = new MeetingService(jdbc, access, alerts, audit);
        reports = new ReportService(jdbc, ledger, new StaffPayService(jdbc, money, store, memberships, audit),
                new BillingPdf(), billingFiles, audit);
        downloads = billingFiles;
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

    private static void assertStatus(Runnable call, HttpStatus status) {
        assertThatThrownBy(call::run).isInstanceOfSatisfying(ResponseStatusException.class,
                e -> assertThat(e.getStatusCode()).isEqualTo(status));
    }

    private static SocietyMembership staff(long userId, SocietyRole role) {
        return SocietyMembership.builder().publicId("m-" + userId).role(role).status(MembershipStatus.APPROVED)
                .user(User.builder().userId(userId).fullName("Person " + userId).build()).build();
    }

    @Test
    void aNoticeForOneFlatIsReadOnlyThereAndCounted() {
        asAdmin();
        PostResponse sent = notices.create("Water", "No water on Sunday", "UNITS", unitA, true, null, null);
        assertThat(sent.notice().people()).isEqualTo(1);
        assertThat(sent.notice().audienceLabel()).isEqualTo("A-101");
        verify(alerts).alertUsers(eq(Set.of(ASHA)), contains("URGENT"), eq("Water"));
        assertThatThrownBy(() -> notices.create("x", "y", "UNITS", "unknown", false, null, null)).hasMessageContaining("flat");
        assertThat(notices.create("All", "Text", "ALL", null, false, null, null).notice().people()).isEqualTo(4);
        assertThat(notices.create("Staff", "Text", "STAFF", null, false, null, null).notice().people()).isEqualTo(1);
        assertStatus(() -> notices.create("Late", "Text", "LATE", null, false, null, null), HttpStatus.CONFLICT);

        enterAs(RAVI, SocietyRole.OWNER);
        assertThat(board.feed(null, 0)).extracting(PostResponse::title).containsExactly("All");
        assertStatus(() -> board.detail(sent.postId()), HttpStatus.NOT_FOUND);
        assertStatus(() -> notices.file(sent.postId()), HttpStatus.NOT_FOUND);
        enterAs(ASHA, SocietyRole.OWNER);
        assertThat(board.feed("NOTICE", 0)).hasSize(2).allMatch(p -> p.notice().people() == 0);

        asAdmin();
        assertThat(board.feed(null, 0)).hasSize(3);
        assertThat(notices.remind(sent.postId())).isEqualTo(1);
        assertStatus(() -> notices.remind(sent.postId()), HttpStatus.CONFLICT);
        enterAs(ASHA, SocietyRole.OWNER);
        notices.seen(List.of(sent.postId()));
        asAdmin();
        assertThat(board.detail(sent.postId()).post().notice().seen()).isEqualTo(1);
        assertStatus(() -> notices.remind(sent.postId()), HttpStatus.CONFLICT);
    }

    @Test
    void aPlannedNoticeWaitsForItsTime() {
        asAdmin();
        LocalDateTime at = LocalDateTime.now().plusHours(2);
        PostResponse planned = notices.create("Lift service", "On Monday", "OWNERS", null, false, at, null);
        assertThat(planned.status()).isEqualTo("PLANNED");
        verifyNoInteractions(alerts);
        enterAs(ASHA, SocietyRole.OWNER);
        assertThat(board.feed(null, 0)).isEmpty();
        assertStatus(() -> board.detail(planned.postId()), HttpStatus.NOT_FOUND);
        SocietyContext.clear();
        assertThat(notices.sendDue(1L, "Demo Greens", dbName, LocalDateTime.now())).isZero();
        assertThat(notices.sendDue(1L, "Demo Greens", dbName, at.plusMinutes(1))).isEqualTo(1);
        assertThat(notices.sendDue(1L, "Demo Greens", dbName, at.plusMinutes(1))).isZero();
        verify(alerts).alertUsers(eq(Set.of(ASHA, RAVI)), anyString(), eq("Lift service"));
        enterAs(ASHA, SocietyRole.OWNER);
        assertThat(board.feed(null, 0)).hasSize(1);
        asAdmin();
        String other = notices.create("Later", "x", "ALL", null, false, at, null).postId();
        board.deletePost(other);
        assertThat(notices.sendDue(1L, "Demo Greens", dbName, at.plusMinutes(1))).isZero();
    }

    @Test
    void machinesRemindOnceBeforeAndOnceAfterTheDay() {
        asAdmin();
        MachineRequest lift = new MachineRequest("Lift", "LIFT", null, today.plusDays(3), 1, "Lift company", "98765 43210",
                today.plusDays(20), 36000, null);
        String id = machines.add(lift).machines().get(0).machineId();
        assertThat(machines.list().machines().get(0).state()).isEqualTo("SOON");
        assertThatThrownBy(() -> machines.add(new MachineRequest("x", "CAR", null, null, null, null, null, null, null, null)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(machineReminders(today)).hasSize(2);
        assertThat(machineReminders(today.plusDays(1))).isEmpty();
        assertThat(machineReminders(today.plusDays(4))).hasSize(1);
        assertThat(machineReminders(today.plusDays(5))).isEmpty();

        var done = machines.service(id, new ServiceRequest(today, "Oil", 3000, null, true)).machines().get(0);
        assertThat(done.nextOn()).isEqualTo(today.plusMonths(1));
        assertThat(done.services()).hasSize(1);
        assertThat(ledger.ledger(null).expenses()).singleElement().satisfies(e -> {
            assertThat(e.title()).isEqualTo("Service: Lift");
            assertThat(e.category()).isEqualTo("LIFT");
        });
        assertThat(machines.stop(id, new StopRequest(true, "Door")).machines().get(0).state()).isEqualTo("STOPPED");
        machines.stop(id, new StopRequest(true, "Door"));
        verify(alerts, times(1)).alertUsers(eq(Set.of(ASHA, RAVI)), anyString(), contains("not working"));
        enterAs(TREASURER, SocietyRole.TREASURER);
        assertThat(machines.list().canChange()).isFalse();
        assertStatus(() -> machines.remove(id), HttpStatus.FORBIDDEN);
        enterAs(ASHA, SocietyRole.OWNER);
        assertStatus(() -> machines.list(), HttpStatus.FORBIDDEN);
    }

    private List<String> machineReminders(LocalDate day) {
        return machines.remindersDue(dbName, day);
    }

    @Test
    void papersOfTheCommitteeStayThere() {
        asAdmin();
        MultipartFile pdf = mock(MultipartFile.class);
        documents.add("House rules", false, true, pdf);
        documents.add("Offers", true, false, pdf);
        String secret = documents.list().stream().filter(d -> d.forCommittee()).findFirst().orElseThrow().documentId();
        enterAs(ASHA, SocietyRole.OWNER);
        var mine = documents.list();
        assertThat(mine).extracting(d -> d.title()).containsExactly("House rules");
        assertThat(documents.open(mine.get(0).documentId()).url()).isEqualTo("https://file");
        documents.open(mine.get(0).documentId());
        assertStatus(() -> documents.open(secret), HttpStatus.NOT_FOUND);
        assertStatus(() -> documents.remove(secret), HttpStatus.FORBIDDEN);
        enterAs(20L, SocietyRole.GUARD);
        assertStatus(() -> documents.list(), HttpStatus.FORBIDDEN);
        enterAs(TREASURER, SocietyRole.COMMITTEE);
        assertThat(documents.list()).hasSize(2).filteredOn(d -> !d.forCommittee()).allMatch(d -> d.readBy() == 1);
    }

    @Test
    void oneVoteForEachFlatAndNumbersOnlyAfterTheEnd() {
        asAdmin();
        MeetingRequest wanted = new MeetingRequest("Yearly meeting", LocalDateTime.now().plusDays(5), "Hall", null,
                List.of("Painting", " ", "New guards"));
        MeetingResponse m = meetings.create(wanted);
        assertThat(m.items()).hasSize(2);
        assertThat(m.voting()).isEqualTo("NONE");
        long item = m.items().get(0).itemId();
        enterAs(ASHA, SocietyRole.OWNER);
        assertStatus(() -> meetings.vote(m.meetingId(), item, unitA, "YES"), HttpStatus.CONFLICT);
        assertThat(meetings.coming(m.meetingId(), unitA, true).flatsComing()).isEqualTo(1);
        assertStatus(() -> meetings.coming(m.meetingId(), unitB, true), HttpStatus.FORBIDDEN);
        assertStatus(() -> meetings.openVoting(m.meetingId(), LocalDateTime.now().plusDays(1)), HttpStatus.FORBIDDEN);

        asAdmin();
        meetings.openVoting(m.meetingId(), LocalDateTime.now().plusDays(1));
        assertStatus(() -> meetings.openVoting(m.meetingId(), LocalDateTime.now().plusDays(2)), HttpStatus.CONFLICT);
        assertStatus(() -> meetings.change(m.meetingId(), new MeetingRequest("Yearly meeting", wanted.meetsAt(), "Hall",
                null, List.of("Something else"))), HttpStatus.CONFLICT);
        enterAs(ASHA, SocietyRole.OWNER);
        meetings.vote(m.meetingId(), item, unitA, "NO");
        var mine = meetings.vote(m.meetingId(), item, unitA, "YES").items().get(0);
        assertThat(mine.votes()).isEqualTo(1);
        assertThat(mine.mine()).containsEntry(unitA, "YES");
        assertThat(mine.yes()).isNull();
        assertStatus(() -> meetings.vote(m.meetingId(), item, unitB, "YES"), HttpStatus.FORBIDDEN);
        enterAs(RAVI, SocietyRole.OWNER);
        meetings.vote(m.meetingId(), item, unitB, "NO");
        asAdmin();
        assertThat(meetings.list().get(0).items().get(0)).satisfies(i -> {
            assertThat(i.votes()).isEqualTo(2);
            assertThat(i.yes()).as("also hidden from the admin").isNull();
            assertThat(i.mine()).isEmpty();
        });
        assertStatus(() -> meetings.minutes(m.meetingId(), "Done"), HttpStatus.CONFLICT);
        db.update("UPDATE meetings SET voting_until = :t, meets_at = :t", Map.of("t", LocalDateTime.now().minusMinutes(1)));
        var over = meetings.minutes(m.meetingId(), "Painting is decided");
        assertThat(over.voting()).isEqualTo("OVER");
        assertThat(over.items().get(0).yes()).isEqualTo(1);
        assertThat(over.items().get(0).no()).isEqualTo(1);
        enterAs(ASHA, SocietyRole.OWNER);
        assertStatus(() -> meetings.vote(m.meetingId(), item, unitA, "NO"), HttpStatus.CONFLICT);
        assertStatus(() -> meetings.cancel(m.meetingId()), HttpStatus.FORBIDDEN);
    }

    @Test
    void aBigExpenseNeedsASecondPerson() {
        asAdmin();
        assertThat(approvals.setLimit(10_000).limit()).isEqualTo(10_000);
        assertThat(ledger.addExpense("Bulbs", 10_000, null, null, null).waiting()).isFalse();
        var big = ledger.addExpense("New pump", 45_000, null, "WATER", null);
        assertThat(big.waiting()).isTrue();
        assertThat(ledger.ledger(null).moneyOut()).isEqualTo(10_000);
        assertStatus(() -> approvals.decide(big.expenseId(), new ApprovalDecision(true, null)), HttpStatus.FORBIDDEN);

        enterAs(ASHA, SocietyRole.OWNER);
        assertStatus(() -> approvals.list(), HttpStatus.FORBIDDEN);
        enterAs(TREASURER, SocietyRole.COMMITTEE);
        assertStatus(() -> approvals.setLimit(0), HttpStatus.FORBIDDEN);
        assertThatThrownBy(() -> approvals.decide(big.expenseId(), new ApprovalDecision(false, " ")))
                .isInstanceOf(IllegalArgumentException.class);
        approvals.decide(big.expenseId(), new ApprovalDecision(true, null));
        assertStatus(() -> approvals.decide(big.expenseId(), new ApprovalDecision(true, null)), HttpStatus.CONFLICT);
        assertThat(ledger.ledger(null).moneyOut()).isEqualTo(55_000);
        asAdmin();
        var back = ledger.addExpense("Sofa", 20_000, null, null, null);
        assertThat(approvals.decide(back.expenseId(), new ApprovalDecision(false, null)).requests())
                .anyMatch(r -> r.status().equals("BACK"));
        assertThat(ledger.ledger(null).moneyOut()).isEqualTo(55_000);

        when(memberships.findInSociety(1L, MembershipStatus.APPROVED)).thenReturn(List.of(staff(ADMIN, SocietyRole.SOCIETY_ADMIN)));
        assertStatus(() -> approvals.setLimit(5000), HttpStatus.CONFLICT);
        assertThat(approvals.setLimit(0).limit()).isZero();
    }

    @Test
    void theMonthInNumbersAndTablesForExcel() {
        asAdmin();
        ledger.addIncome(new IncomeRequest("=HYPERLINK(1)", 12000, today));
        ledger.addExpense("\u0932\u093f\u092b\u094d\u091f", 900, today, "LIFT", null);
        db.update("INSERT INTO complaints (public_id, unit_public_id, unit_label, location_type, raised_by_user_id, "
                + "raised_by_membership_public_id, raised_by_name, description, status, category_code, created_at, resolved_at) "
                + "VALUES (UUID(), :u, 'A-101', 'FLAT', 7, 'm-7', 'Asha', 'Tap', 'RESOLVED', 'PLUMBING', "
                + ":then, :now)", Map.of("u", unitA, "now", LocalDateTime.now(), "then", LocalDateTime.now().minusHours(30)));
        var report = reports.month(null);
        assertThat(report.left()).isEqualTo(11100);
        assertThat(report.repairsFixed()).isEqualTo(1);
        assertThat(report.averageHours()).isEqualTo(30);
        assertThat(text("REPORT")).startsWith("%PDF");
        assertThat(text("EXPENSES")).contains("\"'=HYPERLINK(1)\"").contains("\u0932\u093f\u092b\u094d\u091f").contains("\"900\"");
        assertThat(text("BILLS")).contains("Flat");
        assertThat(text("PAYMENTS")).contains("Reference");
        assertThat(text("ATTENDANCE")).contains("Person 20");
        enterAs(TREASURER, SocietyRole.COMMITTEE);
        assertThat(reports.month(null).money()).isFalse();
        assertStatus(() -> reports.download("PAYMENTS", null), HttpStatus.FORBIDDEN);
        enterAs(TREASURER, SocietyRole.TREASURER);
        assertStatus(() -> reports.download("ATTENDANCE", null), HttpStatus.FORBIDDEN);
        enterAs(ASHA, SocietyRole.OWNER);
        assertStatus(() -> reports.month(null), HttpStatus.FORBIDDEN);
    }

    private String text(String kind) {
        String url = reports.download(kind, null).url();
        return new String(downloads.find(url.substring(url.lastIndexOf('/') + 1)).orElseThrow().pdf(), StandardCharsets.UTF_8);
    }
}
