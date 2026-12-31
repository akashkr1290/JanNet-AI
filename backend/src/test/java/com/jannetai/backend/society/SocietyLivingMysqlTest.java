package com.jannetai.backend.society;

import com.jannetai.backend.entity.User;
import com.jannetai.backend.repository.UserRepository;
import com.jannetai.backend.society.SocietyContext.CurrentSociety;
import com.jannetai.backend.society.admin.AdminDeskService;
import com.jannetai.backend.society.audit.SocietyAudit;
import com.jannetai.backend.society.billing.BillingStore;
import com.jannetai.backend.society.billing.MoneyStore;
import com.jannetai.backend.society.audit.SocietyRateLimiter;
import com.jannetai.backend.society.entity.HouseSide;
import com.jannetai.backend.society.entity.MembershipStatus;
import com.jannetai.backend.society.entity.SocietyMembership;
import com.jannetai.backend.society.entity.SocietyRole;
import com.jannetai.backend.society.gate.ExpectedDeliveryService;
import com.jannetai.backend.society.gate.GateAccess;
import com.jannetai.backend.society.gate.GateMedia;
import com.jannetai.backend.society.gate.GateRules;
import com.jannetai.backend.society.gate.GateStore;
import com.jannetai.backend.society.gate.GateStore.PassRow;
import com.jannetai.backend.society.living.AmenityMoneyService;
import com.jannetai.backend.society.living.AmenityService;
import com.jannetai.backend.society.living.ContactService;
import com.jannetai.backend.society.living.LivingStore;
import com.jannetai.backend.society.living.MoveService;
import com.jannetai.backend.society.living.dto.LivingDtos.AmenityRequest;
import com.jannetai.backend.society.living.dto.LivingDtos.BookRequest;
import com.jannetai.backend.society.living.dto.LivingDtos.BookingDecision;
import com.jannetai.backend.society.living.dto.LivingDtos.BookingPaidRequest;
import com.jannetai.backend.society.living.dto.LivingDtos.BookingSettleRequest;
import com.jannetai.backend.society.living.dto.LivingDtos.ClosureRequest;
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
import java.util.Map;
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
        amenities = new AmenityService(jdbc, store, access, mock(GateMedia.class), alerts, audit, limiter);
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
        assertThatThrownBy(() -> amenities.add(facility("Hall", 10, 11, 2, 0, false, null)))
                .isInstanceOf(IllegalArgumentException.class);
        String hall = amenities.add(facility("Community hall", 10, 19, 2, 500, false, null)).get(0).amenityId();
        LocalDate day = today.plusDays(2);
        BookRequest noon = new BookRequest(unit, day, 12, null, null);

        enterAs(SON, SocietyRole.FAMILY);
        assertThatThrownBy(() -> amenities.book(hall, noon)).as("has a price, needs the right to pay")
                .isInstanceOf(ResponseStatusException.class);
        enterAs(OWNER, SocietyRole.OWNER);
        assertThat(amenities.day(hall, day).slots()).extracting(SlotResponse::startHour).containsExactly(10, 12, 14, 16);
        assertThatThrownBy(() -> amenities.book(hall, new BookRequest(unit, day, 13, null, null))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> amenities.book(hall, new BookRequest(unit, today.minusDays(1), 12, null, null)))
                .isInstanceOf(IllegalArgumentException.class);
        var booked = amenities.book(hall, noon);
        assertThat(booked.price()).isEqualTo(500);
        assertThat(amenities.day(hall, day).slots().get(1).state()).isEqualTo("MINE");

        enterAs(NEIGHBOUR, SocietyRole.OWNER);
        assertThat(amenities.day(hall, day).slots().get(1).state()).isEqualTo("TAKEN");
        assertThat(amenities.day(hall, day).slots().get(1).bookedBy()).isNull();
        assertThatThrownBy(() -> amenities.book(hall, new BookRequest(other, day, 12, null, null))).hasMessageContaining("just booked");
        assertThatThrownBy(() -> amenities.cancel(booked.bookingId())).isInstanceOf(ResponseStatusException.class);
        assertThat(amenities.bookings()).isEmpty();

        enterAs(OWNER, SocietyRole.OWNER);
        amenities.cancel(booked.bookingId());
        enterAs(NEIGHBOUR, SocietyRole.OWNER);
        assertThat(amenities.book(hall, new BookRequest(other, day, 12, null, null)).unitLabel()).isEqualTo("A-102");
        amenities.book(hall, new BookRequest(other, day, 14, null, null));
        amenities.book(hall, new BookRequest(other, day, 16, null, null));
        assertThatThrownBy(() -> amenities.book(hall, new BookRequest(other, day.plusDays(1), 10, null, null)))
                .hasMessageContaining("already has 3");

        enterAs(ADMIN, SocietyRole.SOCIETY_ADMIN);
        assertThat(amenities.bookings()).hasSize(3);
        assertThat(amenities.day(hall, day).slots().get(1).bookedBy()).isEqualTo("A-102, Person 9");
        assertThat(amenities.remove(hall)).isEmpty();
        assertThat(amenities.bookings()).isEmpty();
        verify(alerts, org.mockito.Mockito.times(3)).alertUser(eq(NEIGHBOUR), contains("booking cancelled"), anyString());
    }

    private static AmenityRequest facility(String name, int open, int close, int slot, int price, boolean approval,
                                           Integer monthLimit) {
        return new AmenityRequest(name, "HALL", "Ground floor", null, open, close, slot, null, 80, price, 0, 30, approval,
                monthLimit, false);
    }

    @Test
    void theAdminApprovesClosesAndLimitsAFacility() {
        enterAs(ADMIN, SocietyRole.SOCIETY_ADMIN);
        String hall = amenities.add(facility("Community hall", 10, 18, 4, 0, true, 2)).get(0).amenityId();
        LocalDate first = today.withDayOfMonth(1).plusMonths(1);
        LocalDate day = first.isAfter(today.plusDays(28)) ? today.plusDays(1) : first;

        enterAs(OWNER, SocietyRole.OWNER);
        assertThatThrownBy(() -> amenities.book(hall, new BookRequest(unit, day, 10, 81, null)))
                .isInstanceOf(IllegalArgumentException.class);
        var asked = amenities.book(hall, new BookRequest(unit, day, 10, 60, "Birthday"));
        assertThat(asked.status()).isEqualTo("WAITING");
        assertThat(asked.canDecide()).isFalse();
        enterAs(NEIGHBOUR, SocietyRole.OWNER);
        assertThat(amenities.day(hall, day).slots().get(0).state()).as("a waiting booking holds the time").isEqualTo("TAKEN");
        assertThatThrownBy(() -> amenities.decide(asked.bookingId(), new BookingDecision(true, null)))
                .isInstanceOf(ResponseStatusException.class);

        db.update("INSERT INTO bills (public_id, period, unit_public_id, unit_label, amount, status, due_on) VALUES "
                + "(UUID(), '2026-01', :u, 'A-101', 2500, 'DUE', '2026-01-10')", Map.of("u", unit));
        enterAs(ADMIN, SocietyRole.SOCIETY_ADMIN);
        assertThat(amenities.bookings()).singleElement().satisfies(b -> {
            assertThat(b.canDecide()).isTrue();
            assertThat(b.lateBills()).isTrue();
            assertThat(b.guests()).isEqualTo(60);
            assertThat(b.note()).isEqualTo("Birthday");
        });
        assertThatThrownBy(() -> amenities.decide(asked.bookingId(), new BookingDecision(false, " ")))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(amenities.decide(asked.bookingId(), new BookingDecision(false, "Painting")).status()).isEqualTo("REFUSED");
        assertThatThrownBy(() -> amenities.decide(asked.bookingId(), new BookingDecision(true, null)))
                .isInstanceOf(ResponseStatusException.class);
        assertThat(amenities.bookings()).isEmpty();

        enterAs(OWNER, SocietyRole.OWNER);
        String again = amenities.book(hall, new BookRequest(unit, day, 10, null, null)).bookingId();
        assertThatThrownBy(() -> amenities.book(hall, new BookRequest(unit, day, 10, null, null))).hasMessageContaining("already has this time");
        amenities.book(hall, new BookRequest(unit, day, 14, null, null));
        enterAs(ADMIN, SocietyRole.SOCIETY_ADMIN);
        assertThat(amenities.decide(again, new BookingDecision(true, null)).status()).isEqualTo("BOOKED");

        // 2 a month for one flat, also when another time is free; then late bills
        amenities.change(hall, facility("Community hall", 10, 22, 4, 0, true, 2));
        enterAs(OWNER, SocietyRole.OWNER);
        assertThatThrownBy(() -> amenities.book(hall, new BookRequest(unit, day, 18, null, null))).hasMessageContaining("at most 2 times");
        enterAs(ADMIN, SocietyRole.SOCIETY_ADMIN);
        amenities.change(hall, new AmenityRequest("Community hall", "HALL", null, true, 10, 22, 4, 1, null, 0, 0, 30, false, null, true));
        enterAs(OWNER, SocietyRole.OWNER);
        assertThatThrownBy(() -> amenities.book(hall, new BookRequest(unit, day, 18, null, null))).hasMessageContaining("late bills");

        // closed: the bookings go, nobody can book, open again later
        enterAs(ADMIN, SocietyRole.SOCIETY_ADMIN);
        assertThatThrownBy(() -> amenities.close(hall, new ClosureRequest(day, day, ""))).isInstanceOf(IllegalArgumentException.class);
        String closure = amenities.close(hall, new ClosureRequest(day, day.plusDays(1), "Cleaning")).get(0).closures().get(0).closureId();
        assertThat(amenities.bookings()).isEmpty();
        verify(alerts, org.mockito.Mockito.times(2)).alertUser(eq(OWNER), contains("booking cancelled"), contains("Cleaning"));
        enterAs(NEIGHBOUR, SocietyRole.OWNER);
        assertThat(amenities.day(hall, day).closedWhy()).isEqualTo("Cleaning");
        assertThat(amenities.day(hall, day).slots()).allMatch(s -> "CLOSED".equals(s.state()));
        assertThatThrownBy(() -> amenities.book(hall, new BookRequest(other, day, 10, null, null))).hasMessageContaining("Cleaning");
        enterAs(ADMIN, SocietyRole.SOCIETY_ADMIN);
        amenities.openAgain(hall, closure);
        enterAs(NEIGHBOUR, SocietyRole.OWNER);
        assertThat(amenities.book(hall, new BookRequest(other, day, 10, null, null)).status()).isEqualTo("BOOKED");
    }

    @Test
    void guestParkingHasPlacesAndTheGymNeedsNoBooking() {
        enterAs(ADMIN, SocietyRole.SOCIETY_ADMIN);
        String parking = amenities.add(new AmenityRequest("Guest parking", "GUEST_PARKING", null, true, 0, 24, 24, 2, null,
                0, 0, 30, false, null, false)).get(0).amenityId();
        String gym = amenities.add(new AmenityRequest("Gym", "GYM", null, false, 5, 22, null, null, null, null, null, null,
                null, null, null)).stream().filter(a -> a.name().equals("Gym")).findFirst().orElseThrow().amenityId();
        LocalDate day = today.plusDays(3);
        enterAs(OWNER, SocietyRole.OWNER);
        amenities.book(parking, new BookRequest(unit, day, 0, null, null));
        assertThat(amenities.day(gym, day).slots()).isEmpty();
        assertThatThrownBy(() -> amenities.book(gym, new BookRequest(unit, day, 5, null, null))).hasMessageContaining("no booking needed");
        enterAs(NEIGHBOUR, SocietyRole.OWNER);
        assertThat(amenities.day(parking, day).slots().get(0)).satisfies(s -> {
            assertThat(s.state()).isEqualTo("FREE");
            assertThat(s.free()).isEqualTo(1);
        });
        amenities.book(parking, new BookRequest(other, day, 0, null, null));
        enterAs(ADMIN, SocietyRole.SOCIETY_ADMIN);
        assertThat(amenities.day(parking, day).slots().get(0).state()).isEqualTo("TAKEN");
        assertThat(amenities.day(parking, day).slots().get(0).bookedBy()).contains("A-101").contains("A-102");
    }

    @Test
    void thePriceIsIncomeAndTheDepositGoesBack() {
        BillingStore bills = new BillingStore();
        MoneyStore money = new MoneyStore();
        AmenityMoneyService booking = new AmenityMoneyService(new SocietyJdbc(registry), new LivingStore(), money, bills, alerts, mock(SocietyAudit.class));
        enterAs(ADMIN, SocietyRole.SOCIETY_ADMIN);
        String hall = amenities.add(new AmenityRequest("Hall", "HALL", null, true, 6, 22, 4, 1, null, 1500, 2000, 30, false, null,
                false)).get(0).amenityId();
        enterAs(OWNER, SocietyRole.OWNER);
        String first = amenities.book(hall, new BookRequest(unit, today.plusDays(1), 6, null, null)).bookingId();
        String second = amenities.book(hall, new BookRequest(unit, today.plusDays(1), 10, null, null)).bookingId();
        assertThatThrownBy(booking::list).isInstanceOf(ResponseStatusException.class);

        enterAs(ADMIN, SocietyRole.SOCIETY_ADMIN);
        assertThat(booking.list()).extracting(b -> b.state()).containsExactly("UNPAID", "UNPAID");
        assertThatThrownBy(() -> booking.paid(first, new BookingPaidRequest("CARD", null))).isInstanceOf(IllegalArgumentException.class);
        booking.paid(first, new BookingPaidRequest("CASH", null));
        assertThatThrownBy(() -> booking.paid(first, new BookingPaidRequest("CASH", null))).hasMessageContaining("already paid");
        booking.paid(second, new BookingPaidRequest("UPI", null));
        assertThat(money.incomes(db, today, today)).extracting(i -> i.amount()).containsExactly(1500, 1500);
        booking.notPaid(second);
        assertThat(money.incomes(db, today, today)).hasSize(1);
        booking.paid(second, new BookingPaidRequest("UPI", null));
        assertThatThrownBy(() -> booking.settle(first, new BookingSettleRequest(0, null))).hasMessageContaining("nothing to give back");
        assertThat(amenities.bookings()).allMatch(b -> b.paid());

        // the day is over: 500 of the deposit is kept
        db.update("UPDATE amenity_bookings SET booked_on = :d WHERE public_id = :id", Map.of("d", today.minusDays(1), "id", first));
        assertThat(booking.list()).filteredOn(b -> b.bookingId().equals(first)).allMatch(b -> b.giveBack() == 2000 && b.state().equals("GIVE_BACK"));
        assertThatThrownBy(() -> booking.settle(first, new BookingSettleRequest(500, null))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> booking.settle(first, new BookingSettleRequest(2001, "x"))).isInstanceOf(IllegalArgumentException.class);
        assertThat(booking.settle(first, new BookingSettleRequest(500, "Broken chair"))).hasSize(1);
        assertThat(money.incomes(db, today, today)).extracting(i -> i.amount()).containsExactly(1500, 1500, 500);

        // cancelled after paying: price and deposit go back, 300 are kept
        amenities.cancel(second);
        assertThat(booking.list()).singleElement().satisfies(b -> {
            assertThat(b.cancelled()).isTrue();
            assertThat(b.giveBack()).isEqualTo(3500);
        });
        assertThat(booking.settle(second, new BookingSettleRequest(300, "Late cancel"))).isEmpty();
        assertThat(bills.expenses(db, today, today)).singleElement().satisfies(e -> {
            assertThat(e.amount()).isEqualTo(1200);
            assertThat(e.source()).isEqualTo("BOOKING");
        });
    }

    @Test
    void theHomeCountsWhatWaitsAndTheListShowsEveryFlat() {
        db.update("INSERT INTO units (public_id, label) VALUES (:a, 'A-101'), (:b, 'A-102')", Map.of("a", unit, "b", other));
        SocietyMembership asks = SocietyMembership.builder().publicId("p").role(SocietyRole.TENANT).proofKey("k")
                .status(MembershipStatus.PENDING).unitPublicId(other).user(User.builder().userId(30L).fullName("New").build()).build();
        when(memberships.findInSociety(1L, MembershipStatus.PENDING)).thenReturn(List.of(asks));
        when(memberships.findInSociety(1L, MembershipStatus.APPROVED)).thenReturn(List.of(son));
        when(memberships.findInSocietyForUnits(1L, MembershipStatus.APPROVED, List.of(unit))).thenReturn(List.of(son));
        db.update("INSERT INTO bills (public_id, period, unit_public_id, unit_label, amount, status, due_on) VALUES "
                + "(UUID(), '2026-01', :a, 'A-101', 2500, 'DUE', '2026-01-10'), (UUID(), '2026-02', :a, 'A-101', 2500, 'DUE', "
                + "'2026-02-10'), (UUID(), '2026-02', :b, 'A-102', 2600, 'PAID', '2026-02-10')", Map.of("a", unit, "b", other));
        db.update("INSERT INTO bill_payments (public_id, bill_id, amount, method, paid_on, status, entered_by_user_id, entered_at) "
                + "SELECT UUID(), bill_id, 2600, 'CASH', '2026-02-05', 'CONFIRMED', 1, NOW() FROM bills WHERE status = 'PAID'", Map.of());
        db.update("INSERT INTO resident_vehicles (public_id, unit_public_id, unit_label, plate, vehicle_type, added_by_user_id, created_at) "
                + "VALUES (UUID(), :a, 'A-101', 'UP32AB1234', 'CAR', 7, NOW())", Map.of("a", unit));
        enterAs(ADMIN, SocietyRole.SOCIETY_ADMIN);
        amenities.add(facility("Community hall", 10, 18, 4, 0, true, null));
        String hall = amenities.list().get(0).amenityId();
        enterAs(OWNER, SocietyRole.OWNER);
        amenities.book(hall, new BookRequest(unit, today.plusDays(1), 10, null, null));

        AdminDeskService desk = new AdminDeskService(new SocietyJdbc(registry), memberships);
        assertThatThrownBy(desk::today).isInstanceOf(ResponseStatusException.class);
        enterAs(ADMIN, SocietyRole.SOCIETY_ADMIN);
        var now = desk.today();
        assertThat(now.flats()).isEqualTo(2);
        assertThat(now.joinRequests()).isEqualTo(1);
        assertThat(now.joinRequestsWithProof()).isEqualTo(1);
        assertThat(now.bookingsToApprove()).isEqualTo(1);
        assertThat(now.lateRepairs() + now.gateReports() + now.visitorsInside() + now.openSos()).isZero();
        assertThat(now.bills()).isEqualTo(new com.jannetai.backend.society.admin.dto.AdminDtos.BillsNow("2026-02", 2, 1, 2600, 2500, 1));
        assertThat(desk.flats()).hasSize(2).first().satisfies(f -> {
            assertThat(f.label()).isEqualTo("A-101");
            assertThat(f.due()).isEqualTo(5000);
            assertThat(f.lateBills()).isEqualTo(2);
            assertThat(f.vehicles()).containsExactly("UP32AB1234");
            assertThat(f.people()).singleElement().satisfies(x -> assertThat(x.phone()).isNull());
        });
        assertThat(desk.flat(unit).flat().people().get(0).membershipId()).isEqualTo("m8");
        assertThatThrownBy(() -> desk.flat("nope")).isInstanceOf(ResponseStatusException.class);

        AdminRemovals removals = new AdminRemovals(new SocietyJdbc(registry));
        removals.ask("m2", 1L, "Person 1");
        removals.ask("m2", 1L, "Person 1");
        assertThat(removals.open()).containsOnlyKeys("m2");
        removals.forget("m2");
        assertThat(removals.open()).isEmpty();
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
