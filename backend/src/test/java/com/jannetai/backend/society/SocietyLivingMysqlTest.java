package com.jannetai.backend.society;

import com.jannetai.backend.entity.User;
import com.jannetai.backend.repository.UserRepository;
import com.jannetai.backend.society.SocietyContext.CurrentSociety;
import com.jannetai.backend.society.audit.SocietyAudit;
import com.jannetai.backend.society.audit.SocietyRateLimiter;
import com.jannetai.backend.society.entity.HouseSide;
import com.jannetai.backend.society.entity.MembershipStatus;
import com.jannetai.backend.society.entity.SocietyMembership;
import com.jannetai.backend.society.entity.SocietyRole;
import com.jannetai.backend.society.gate.ExpectedDeliveryService;
import com.jannetai.backend.society.gate.GateAccess;
import com.jannetai.backend.society.gate.GateRules;
import com.jannetai.backend.society.gate.GateStore;
import com.jannetai.backend.society.gate.GateStore.PassRow;
import com.jannetai.backend.society.living.AmenityService;
import com.jannetai.backend.society.living.ContactService;
import com.jannetai.backend.society.living.LivingStore;
import com.jannetai.backend.society.living.MoveService;
import com.jannetai.backend.society.living.dto.LivingDtos.AmenityRequest;
import com.jannetai.backend.society.living.dto.LivingDtos.BookRequest;
import com.jannetai.backend.society.living.dto.LivingDtos.ContactRequest;
import com.jannetai.backend.society.living.dto.LivingDtos.ExpectRequest;
import com.jannetai.backend.society.living.dto.LivingDtos.MoveRequest;
import com.jannetai.backend.society.living.dto.LivingDtos.SlotResponse;
import com.jannetai.backend.society.repository.SocietyMembershipRepository;
import com.jannetai.backend.society.workforce.WorkforceStore;
import com.jannetai.backend.society.workforce.WorkforceStore.HelperRow;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Contacts, expected deliveries, moving and amenities (society migration V9) against a real society database,
 * as the society's own MySQL user. Same setup and skip rule as SocietyIsolationTest.
 */
class SocietyLivingMysqlTest {

    private static final long ADMIN = 1L;
    private static final long OWNER = 7L;
    private static final long SON = 8L;
    private static final long NEIGHBOUR = 9L;
    private static final long GUARD = 5L;

    private SocietyProvisioner provisioner;
    private SocietyDataSourceRegistry registry;
    private NamedParameterJdbcTemplate db;
    private String dbName;
    private final String unit = UUID.randomUUID().toString();
    private final String other = UUID.randomUUID().toString();
    private final LocalDate today = GateRules.indianDate(LocalDateTime.now());
    private final SocietyMembershipRepository memberships = mock(SocietyMembershipRepository.class);
    private final SocietyAlerts alerts = mock(SocietyAlerts.class);
    private SocietyMembership son;

    private ContactService contacts;
    private MoveService moves;
    private AmenityService amenities;
    private ExpectedDeliveryService expected;

    @BeforeEach
    void setUp() {
        String user = System.getenv("SOCIETY_PROVISIONER_USERNAME");
        assumeTrue(user != null && !user.isBlank(), "SOCIETY_PROVISIONER_USERNAME not set: society MySQL test skipped");
        SocietyProperties properties = new SocietyProperties();
        properties.setDbHost(env("DB_HOST", "localhost"));
        properties.setDbPort(Integer.parseInt(env("DB_PORT", "3306")));
        properties.setProvisionerUsername(user);
        properties.setProvisionerPassword(env("SOCIETY_PROVISIONER_PASSWORD", ""));
        properties.setCredentialSecret("test-only-society-credential-secret-32-bytes-plus");
        SocietyCredentials credentials = new SocietyCredentials(properties);
        provisioner = new SocietyProvisioner(properties, credentials);
        registry = new SocietyDataSourceRegistry(properties, credentials);
        SocietyJdbc jdbc = new SocietyJdbc(registry);
        dbName = SocietyNames.dbNameFor("it_l_" + UUID.randomUUID().toString().replace("-", "").substring(0, 8));
        provisioner.provisionNew(dbName);
        db = jdbc.forDatabase(dbName);

        UserRepository users = mock(UserRepository.class);
        when(users.findById(any())).thenAnswer(i -> Optional.of(User.builder().userId(i.getArgument(0))
                .fullName("Person " + i.getArgument(0)).build()));
        SocietyMembership owner = lives(OWNER, SocietyRole.OWNER, null, unit, "A-101");
        son = lives(SON, SocietyRole.FAMILY, HouseSide.OWNER, unit, "A-101");
        SocietyMembership neighbour = lives(NEIGHBOUR, SocietyRole.OWNER, null, other, "A-102");
        when(memberships.findInSocietyForUnits(1L, MembershipStatus.APPROVED, Set.of(unit))).thenReturn(List.of(owner, son));
        when(memberships.findInSocietyForUnits(1L, MembershipStatus.APPROVED, Set.of(other))).thenReturn(List.of(neighbour));
        GateAccess access = new GateAccess(memberships, users);
        LivingStore store = new LivingStore();
        SocietyAudit audit = mock(SocietyAudit.class);
        SocietyRateLimiter limiter = mock(SocietyRateLimiter.class);
        contacts = new ContactService(jdbc, store, audit);
        moves = new MoveService(jdbc, store, access, alerts, audit, limiter);
        amenities = new AmenityService(jdbc, store, access, alerts, audit, limiter);
        expected = new ExpectedDeliveryService(jdbc, new GateStore(), access, limiter);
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

    private SocietyMembership lives(long id, SocietyRole role, HouseSide familyOf, String unitId, String label) {
        SocietyMembership m = SocietyMembership.builder().publicId("m" + id).role(role).familyOf(familyOf)
                .status(MembershipStatus.APPROVED).unitPublicId(unitId).unitLabel(label).livesHere(true).mayPay(role != SocietyRole.FAMILY)
                .mayMakeCodes(true).user(User.builder().userId(id).fullName("Person " + id).build()).build();
        when(memberships.findForUserInSociety(id, 1L, MembershipStatus.APPROVED)).thenReturn(List.of(m));
        return m;
    }

    private void enterAs(long userId, SocietyRole... roles) {
        SocietyContext.set(new CurrentSociety(1L, "s", "Demo Greens", dbName, userId, Set.of(roles)));
    }

    private static String env(String name, String fallback) {
        String value = System.getenv(name);
        return value == null || value.isBlank() ? fallback : value;
    }

    @Test
    void onlyTheAdminKeepsTheContacts() {
        enterAs(ADMIN, SocietyRole.SOCIETY_ADMIN);
        assertThat(contacts.add(new ContactRequest(" Main gate ", "0120 412 3456", null))).hasSize(1);
        assertThatThrownBy(() -> contacts.add(new ContactRequest("Gate", "call me", null)))
                .isInstanceOf(IllegalArgumentException.class);
        enterAs(OWNER, SocietyRole.OWNER);
        var list = contacts.list();
        assertThat(list.get(0).phone()).isEqualTo("01204123456");
        assertThatThrownBy(() -> contacts.remove(list.get(0).contactId())).isInstanceOf(ResponseStatusException.class);
        enterAs(ADMIN, SocietyRole.SOCIETY_ADMIN);
        assertThat(contacts.remove(list.get(0).contactId())).isEmpty();
    }

    @Test
    void anExpectedDeliveryIsUsedOnceAndCanBeCancelled() {
        enterAs(OWNER, SocietyRole.OWNER);
        assertThat(expected.add(new ExpectRequest(unit, "Swiggy", null, "LET_IN"))).hasSize(1);
        var two = expected.add(new ExpectRequest(unit, "Amazon", today.plusDays(1), "leave_at_gate"));
        assertThat(two).extracting(e -> e.company()).containsExactly("Swiggy", "Amazon");
        assertThatThrownBy(() -> expected.add(new ExpectRequest(other, "Swiggy", null, "LET_IN")))
                .isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(() -> expected.add(new ExpectRequest(unit, "Swiggy", today.plusDays(8), "LET_IN")))
                .isInstanceOf(IllegalArgumentException.class);

        GateStore store = new GateStore();
        var row = store.openExpected(db, List.of(unit), today).get(0);
        assertThat(store.useExpected(db, row.id(), LocalDateTime.now())).isTrue();
        assertThat(store.useExpected(db, row.id(), LocalDateTime.now())).isFalse();
        enterAs(NEIGHBOUR, SocietyRole.OWNER);
        assertThatThrownBy(() -> expected.cancel(two.get(1).deliveryId())).isInstanceOf(ResponseStatusException.class);
        enterAs(SON, SocietyRole.FAMILY);
        son.setMayMakeCodes(false);
        assertThatThrownBy(() -> expected.cancel(two.get(1).deliveryId())).isInstanceOf(ResponseStatusException.class);
        son.setMayMakeCodes(true);
        assertThat(expected.cancel(two.get(1).deliveryId())).isEmpty();
    }

    @Test
    void aMoveIsApprovedAndTheGuardSeesItOnTheDay() {
        enterAs(SON, SocietyRole.FAMILY);
        assertThatThrownBy(() -> moves.ask(new MoveRequest(unit, "OUT", today, "MORNING", null, null)))
                .isInstanceOf(ResponseStatusException.class);
        enterAs(OWNER, SocietyRole.OWNER);
        var asked = moves.ask(new MoveRequest(unit, "out", today, "morning", "up32ab1234", "Tempo"));
        var second = moves.ask(new MoveRequest(unit, "IN", today.plusDays(3), "EVENING", null, null));
        assertThat(asked.status()).isEqualTo("WAITING");
        assertThat(asked.canCancel()).isTrue();
        assertThat(asked.canDecide()).isFalse();
        assertThatThrownBy(() -> moves.decide(asked.moveId(), true, null)).isInstanceOf(ResponseStatusException.class);

        enterAs(ADMIN, SocietyRole.SOCIETY_ADMIN);
        assertThat(moves.list()).hasSize(2);
        assertThatThrownBy(() -> moves.decide(second.moveId(), false, " ")).isInstanceOf(IllegalArgumentException.class);
        assertThat(moves.decide(second.moveId(), false, "Lift repair").status()).isEqualTo("REFUSED");
        assertThat(moves.decide(asked.moveId(), true, null).status()).isEqualTo("APPROVED");
        assertThatThrownBy(() -> moves.decide(asked.moveId(), false, "No")).isInstanceOf(ResponseStatusException.class);
        verify(alerts).alertUser(eq(OWNER), anyString(), contains("was refused: Lift repair"));

        enterAs(GUARD, SocietyRole.GUARD);
        assertThat(moves.today()).hasSize(1);
        assertThat(moves.today().get(0).vehiclePlate()).isEqualTo("UP 32 AB 1234");
        enterAs(OWNER, SocietyRole.OWNER);
        assertThat(moves.list()).hasSize(2);
        assertThat(moves.cancel(asked.moveId()).status()).isEqualTo("CANCELLED");
        enterAs(GUARD, SocietyRole.GUARD);
        assertThat(moves.today()).isEmpty();
    }

    @Test
    void aTimeIsBookedOnceAndFreeAgainAfterCancelling() {
        enterAs(ADMIN, SocietyRole.SOCIETY_ADMIN);
        assertThatThrownBy(() -> amenities.add(new AmenityRequest("Hall", null, 10, 11, 2, 0, 30)))
                .isInstanceOf(IllegalArgumentException.class);
        String hall = amenities.add(new AmenityRequest("Community hall", "Ground floor", 10, 19, 2, 500, 30)).get(0).amenityId();
        LocalDate day = today.plusDays(2);
        BookRequest noon = new BookRequest(unit, day, 12);

        enterAs(SON, SocietyRole.FAMILY);
        assertThatThrownBy(() -> amenities.book(hall, noon)).as("has a price, needs the right to pay")
                .isInstanceOf(ResponseStatusException.class);
        enterAs(OWNER, SocietyRole.OWNER);
        assertThat(amenities.day(hall, day).slots()).extracting(SlotResponse::startHour).containsExactly(10, 12, 14, 16);
        assertThatThrownBy(() -> amenities.book(hall, new BookRequest(unit, day, 13))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> amenities.book(hall, new BookRequest(unit, today.minusDays(1), 12)))
                .isInstanceOf(IllegalArgumentException.class);
        var booked = amenities.book(hall, noon);
        assertThat(booked.price()).isEqualTo(500);
        assertThat(amenities.day(hall, day).slots().get(1).state()).isEqualTo("MINE");

        enterAs(NEIGHBOUR, SocietyRole.OWNER);
        assertThat(amenities.day(hall, day).slots().get(1).state()).isEqualTo("TAKEN");
        assertThat(amenities.day(hall, day).slots().get(1).bookedBy()).isNull();
        assertThatThrownBy(() -> amenities.book(hall, new BookRequest(other, day, 12))).hasMessageContaining("just booked");
        assertThatThrownBy(() -> amenities.cancel(booked.bookingId())).isInstanceOf(ResponseStatusException.class);
        assertThat(amenities.bookings()).isEmpty();

        enterAs(OWNER, SocietyRole.OWNER);
        amenities.cancel(booked.bookingId());
        enterAs(NEIGHBOUR, SocietyRole.OWNER);
        assertThat(amenities.book(hall, new BookRequest(other, day, 12)).unitLabel()).isEqualTo("A-102");
        amenities.book(hall, new BookRequest(other, day, 14));
        amenities.book(hall, new BookRequest(other, day, 16));
        assertThatThrownBy(() -> amenities.book(hall, new BookRequest(other, day.plusDays(1), 10)))
                .hasMessageContaining("already has 3");

        enterAs(ADMIN, SocietyRole.SOCIETY_ADMIN);
        assertThat(amenities.bookings()).hasSize(3);
        assertThat(amenities.day(hall, day).slots().get(1).bookedBy()).isEqualTo("A-102, Person 9");
        assertThat(amenities.remove(hall)).isEmpty();
        assertThat(amenities.bookings()).isEmpty();
        verify(alerts, org.mockito.Mockito.times(3)).alertUser(eq(NEIGHBOUR), contains("booking cancelled"), anyString());
    }

    @Test
    void regularCodesAndTheDayRateAreStored() {
        LocalDateTime now = LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS);
        GateStore gate = new GateStore();
        gate.insertPass(db, new PassRow(0, UUID.randomUUID().toString(), "048213", unit, "A-101", OWNER, "Asha", "Tutor",
                "SERVICE", 1, null, now.minusDays(40), now.plusDays(50), "ACTIVE", null, now.minusDays(40), true));
        assertThat(gate.activePassesWithCode(db, "048213").get(0).regular()).isTrue();
        assertThat(gate.passesBy(db, OWNER, now.minusDays(30), 10)).as("old, but still works").hasSize(1);

        WorkforceStore workforce = new WorkforceStore();
        long id = workforce.insertHelper(db, new HelperRow(0, UUID.randomUUID().toString(), "Sunita", "9876543210", "MAID",
                "527318", "ACTIVE", OWNER, null));
        workforce.linkUnit(db, id, unit, "A-101", OWNER);
        assertThat(workforce.setDayRate(db, id, unit, 150)).isTrue();
        assertThat(workforce.setDayRate(db, id, unit, 150)).as("the same again").isTrue();
        assertThat(workforce.setDayRate(db, id, other, 150)).isFalse();
        assertThat(workforce.helperUnits(db, List.of(id)).get(id).get(0).dayRate()).isEqualTo(150);
        workforce.setDayRate(db, id, unit, null);
        assertThat(workforce.helperUnits(db, List.of(id)).get(id).get(0).dayRate()).isNull();
    }
}
