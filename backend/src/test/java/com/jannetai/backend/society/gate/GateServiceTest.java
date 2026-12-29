package com.jannetai.backend.society.gate;

import com.jannetai.backend.entity.User;
import com.jannetai.backend.repository.UserRepository;
import com.jannetai.backend.society.SocietyAlerts;
import com.jannetai.backend.society.SocietyContext;
import com.jannetai.backend.society.SocietyContext.CurrentSociety;
import com.jannetai.backend.society.SocietyJdbc;
import com.jannetai.backend.society.entity.MembershipStatus;
import com.jannetai.backend.society.entity.SocietyMembership;
import com.jannetai.backend.society.entity.SocietyRole;
import com.jannetai.backend.society.gate.GateStore.EntryRow;
import com.jannetai.backend.society.gate.GateStore.NewEntry;
import com.jannetai.backend.society.gate.GateStore.UnitRef;
import com.jannetai.backend.society.gate.dto.GateEntryResponse;
import com.jannetai.backend.society.repository.SocietyMembershipRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Gate rules for guards and residents; the SQL itself runs against MySQL in SocietyGateMysqlTest. */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class GateServiceTest {

    static final long GUARD = 5L;
    static final long RESIDENT = 7L;
    static final String UNIT = "11111111-1111-1111-1111-111111111111";
    static final String ENTRY = "33333333-3333-3333-3333-333333333333";

    @Mock SocietyJdbc societyJdbc;
    @Mock NamedParameterJdbcTemplate db;
    @Mock GateStore store;
    @Mock GateMedia media;
    @Mock SocietyMembershipRepository membershipRepository;
    @Mock UserRepository userRepository;
    @Mock SocietyAlerts alerts;

    GateService service;

    @BeforeEach
    void setUp() {
        service = new GateService(societyJdbc, store, media, new GateAccess(membershipRepository, userRepository), alerts);
        when(societyJdbc.current()).thenReturn(db);
        when(store.unit(db, UNIT)).thenReturn(Optional.of(new UnitRef(UNIT, "A-101", true)));
        User guard = new User();
        guard.setFullName("Gopal Singh");
        when(userRepository.findById(GUARD)).thenReturn(Optional.of(guard));
        User resident = new User();
        resident.setUserId(RESIDENT);
        resident.setFullName("Asha Kumari");
        resident.setMobileNumber("9876543210");
        when(userRepository.findById(RESIDENT)).thenReturn(Optional.of(resident));
        SocietyMembership owner = SocietyMembership.builder().publicId("m-1").role(SocietyRole.OWNER).user(resident)
                .status(MembershipStatus.APPROVED).unitPublicId(UNIT).unitLabel("A-101").build();
        when(membershipRepository.findInSocietyForUnits(1L, MembershipStatus.APPROVED, Set.of(UNIT)))
                .thenReturn(List.of(owner));
        when(membershipRepository.findForUserInSociety(RESIDENT, 1L, MembershipStatus.APPROVED)).thenReturn(List.of(owner));
        when(membershipRepository.findForUserInSociety(GUARD, 1L, MembershipStatus.APPROVED)).thenReturn(List.of());
        when(store.updateEntry(eq(db), anyLong(), anyCollection(), anyString(), any())).thenReturn(true);
    }

    @AfterEach
    void clear() {
        SocietyContext.clear();
    }

    static void enterAs(long userId, SocietyRole... roles) {
        SocietyContext.set(new CurrentSociety(1L, "soc-public-id", "Demo Greens", "jn_soc_demo_greens", userId,
                Set.of(roles)));
    }

    static EntryRow row(GateStatus status, String kind, LocalDateTime createdAt) {
        return new EntryRow(42L, ENTRY, kind, "Ravi", "9123456780", 1, "UP32AB1234", "BIKE", "Swiggy", UNIT, "A-101",
                status, null, null, null, GUARD, "Gopal Singh", null, null, null, null, null, null, null, createdAt);
    }

    @Test
    void aDeliveryTheFlatExpectsIsNotAskedAgain() {
        enterAs(GUARD, SocietyRole.GUARD);
        when(store.findEntry(eq(db), anyString())).thenReturn(Optional.of(row(GateStatus.WAITING, "DELIVERY", LocalDateTime.now())));
        when(store.openExpected(eq(db), eq(List.of(UNIT)), any())).thenReturn(List.of(new GateStore.ExpectedRow(3L, "x", UNIT,
                "A-101", "swiggy", GateRules.indianDate(LocalDateTime.now()), "LEAVE_AT_GATE", RESIDENT, "Asha Kumari")));
        when(store.useExpected(eq(db), eq(3L), any())).thenReturn(true);

        service.logVisitor("DELIVERY", "Ravi", null, null, null, null, "Zomato", UNIT, null);
        verify(store, never()).useExpected(any(), anyLong(), any());
        service.logVisitor("DELIVERY", "Ravi", null, null, null, null, "Swiggy Instamart", UNIT, null);

        verify(store).updateEntry(eq(db), eq(42L), anyCollection(), argThat(s -> s.contains("PARCEL_AT_GATE")), any());
        verify(alerts).alertUsers(eq(List.of(RESIDENT)), eq("Demo Greens: delivery"),
                eq("Ravi (Swiggy Instamart) left a parcel at the gate for A-101, as you said before."));
        assertThat(ExpectedDeliveryService.sameCompany("Blink-it", "BLINKIT")).isTrue();
        assertThat(ExpectedDeliveryService.sameCompany("Dominos", null)).isFalse();
        assertThat(ExpectedDeliveryService.sameCompany("BB", "Blinkit BB")).isFalse();
    }

    @Test
    void guardLogsAVisitorAndTheFlatIsAlerted() {
        enterAs(GUARD, SocietyRole.GUARD);
        when(store.findEntry(eq(db), anyString())).thenReturn(Optional.of(row(GateStatus.WAITING, "DELIVERY", LocalDateTime.now())));

        GateEntryResponse r = service.logVisitor("delivery", " Ravi ", "+91 91234 56780", null, "up 32 ab 1234",
                "bike", "Swiggy", UNIT, null);

        ArgumentCaptor<NewEntry> saved = ArgumentCaptor.forClass(NewEntry.class);
        verify(store).insertEntry(eq(db), saved.capture());
        assertThat(saved.getValue().status()).isEqualTo(GateStatus.WAITING);
        assertThat(saved.getValue().visitorPhone()).isEqualTo("9123456780");
        assertThat(saved.getValue().vehiclePlate()).isEqualTo("UP32AB1234");
        assertThat(saved.getValue().unitLabel()).isEqualTo("A-101");
        assertThat(saved.getValue().guardName()).isEqualTo("Gopal Singh");
        verify(alerts).alertUsers(eq(List.of(RESIDENT)), eq("Demo Greens: visitor at the gate"),
                eq("Ravi (delivery, Swiggy) is at the gate for A-101. Open MyNivjan to let them in or not."));
        assertThat(r.number()).isEqualTo("GE-0042");
        assertThat(r.visitorPhone()).isEqualTo("9123456780"); // the guard sees the number
        assertThat(r.noResidentInApp()).isFalse();
    }

    @Test
    void residentsCannotLogVisitors() {
        enterAs(RESIDENT, SocietyRole.OWNER);
        assertThatThrownBy(() -> service.logVisitor("GUEST", "Ravi", null, 1, null, null, null, UNIT, null))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(e -> ((ResponseStatusException) e).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void unknownFlatIsRefused() {
        enterAs(GUARD, SocietyRole.GUARD);
        when(store.unit(db, UNIT)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.logVisitor("GUEST", "Ravi", null, 1, null, null, null, UNIT, null))
                .isInstanceOf(IllegalArgumentException.class);
        verify(store, never()).insertEntry(any(), any());
    }

    @Test
    void residentApprovesAVisitorForTheirFlat() {
        enterAs(RESIDENT, SocietyRole.OWNER);
        when(store.findEntry(db, ENTRY)).thenReturn(Optional.of(row(GateStatus.WAITING, "GUEST", LocalDateTime.now())));

        GateEntryResponse r = service.residentDecision(ENTRY, "approve");

        verify(store).updateEntry(eq(db), eq(42L), argThat(s -> s.contains(GateStatus.WAITING)),
                argThat(sql -> sql.startsWith("status = 'INSIDE', approved_via = 'RESIDENT'")),
                argThat((MapSqlParameterSource p) -> "Asha Kumari".equals(p.getValue("name"))));
        assertThat(r.visitorPhone()).isNull(); // residents do not get the visitor's number
    }

    @Test
    void otherFlatsCannotAnswer() {
        enterAs(RESIDENT, SocietyRole.OWNER);
        when(membershipRepository.findForUserInSociety(RESIDENT, 1L, MembershipStatus.APPROVED)).thenReturn(List.of());
        when(store.findEntry(db, ENTRY)).thenReturn(Optional.of(row(GateStatus.WAITING, "GUEST", LocalDateTime.now())));
        assertThatThrownBy(() -> service.residentDecision(ENTRY, "APPROVE"))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(e -> ((ResponseStatusException) e).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void onlyDeliveriesCanBeLeftAtTheGate() {
        enterAs(RESIDENT, SocietyRole.OWNER);
        when(store.findEntry(db, ENTRY)).thenReturn(Optional.of(row(GateStatus.WAITING, "GUEST", LocalDateTime.now())));
        assertThatThrownBy(() -> service.residentDecision(ENTRY, "LEAVE_AT_GATE")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void secondAnswerLosesWithAConflict() {
        enterAs(RESIDENT, SocietyRole.OWNER);
        when(store.findEntry(db, ENTRY)).thenReturn(Optional.of(row(GateStatus.WAITING, "GUEST", LocalDateTime.now())));
        when(store.updateEntry(eq(db), anyLong(), anyCollection(), anyString(), any())).thenReturn(false);
        assertThatThrownBy(() -> service.residentDecision(ENTRY, "DENY"))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(e -> ((ResponseStatusException) e).getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
    }

    @Test
    void guardMustNoteWhoAgreedOnThePhone() {
        enterAs(GUARD, SocietyRole.GUARD);
        when(store.findEntry(db, ENTRY)).thenReturn(Optional.of(row(GateStatus.WAITING, "GUEST", LocalDateTime.now())));
        assertThatThrownBy(() -> service.guardDecision(ENTRY, "LET_IN", " ")).isInstanceOf(IllegalArgumentException.class);

        service.guardDecision(ENTRY, "let_in", "Mrs Asha said yes");
        verify(store).updateEntry(eq(db), eq(42L), anyCollection(),
                argThat(sql -> sql.contains("approved_via = 'CALL'")),
                argThat((MapSqlParameterSource p) -> "Mrs Asha said yes".equals(p.getValue("note"))));
        verify(alerts).alertUsers(eq(List.of(RESIDENT)), anyString(), anyString());
    }

    @Test
    void guardSeesTheFlatsNumbersOnlyWhileTheVisitorWaits() {
        enterAs(GUARD, SocietyRole.GUARD);
        when(store.findEntry(db, ENTRY)).thenReturn(Optional.of(row(GateStatus.WAITING, "GUEST", LocalDateTime.now())));
        assertThat(service.contacts(ENTRY)).singleElement()
                .satisfies(c -> assertThat(c.mobileNumber()).isEqualTo("9876543210"));

        when(store.findEntry(db, ENTRY)).thenReturn(Optional.of(row(GateStatus.INSIDE, "GUEST", LocalDateTime.now())));
        assertThatThrownBy(() -> service.contacts(ENTRY))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(e -> ((ResponseStatusException) e).getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
    }

    @Test
    void callTheFlatButtonAppearsAfterTwoMinutes() {
        enterAs(GUARD, SocietyRole.GUARD);
        when(store.findEntry(db, ENTRY)).thenReturn(
                Optional.of(row(GateStatus.WAITING, "GUEST", LocalDateTime.now().minusSeconds(30))));
        assertThat(service.detail(ENTRY).actions().canCallFlat()).isFalse();
        when(store.findEntry(db, ENTRY)).thenReturn(
                Optional.of(row(GateStatus.WAITING, "GUEST", LocalDateTime.now().minusSeconds(150))));
        GateEntryResponse r = service.detail(ENTRY);
        assertThat(r.actions().canCallFlat()).isTrue();
        assertThat(r.waitingSeconds()).isGreaterThanOrEqualTo(150);
    }

    @Test
    void exitOnlyForPeopleInside() {
        enterAs(GUARD, SocietyRole.GUARD);
        when(store.findEntry(db, ENTRY)).thenReturn(Optional.of(row(GateStatus.WAITING, "GUEST", LocalDateTime.now())));
        assertThatThrownBy(() -> service.markExit(ENTRY)).isInstanceOf(ResponseStatusException.class);
        when(store.findEntry(db, ENTRY)).thenReturn(Optional.of(row(GateStatus.INSIDE, "GUEST", LocalDateTime.now())));
        service.markExit(ENTRY);
        verify(store).updateEntry(eq(db), eq(42L), anyCollection(), argThat(sql -> sql.startsWith("status = 'LEFT'")), any());
    }

    @Test
    void strangersGetNotFound() {
        enterAs(99L, SocietyRole.TENANT);
        when(membershipRepository.findForUserInSociety(99L, 1L, MembershipStatus.APPROVED)).thenReturn(List.of());
        when(store.findEntry(db, ENTRY)).thenReturn(Optional.of(row(GateStatus.INSIDE, "GUEST", LocalDateTime.now())));
        assertThatThrownBy(() -> service.detail(ENTRY))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(e -> ((ResponseStatusException) e).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void myVisitorsAreLimitedToThirtyDays() {
        enterAs(RESIDENT, SocietyRole.OWNER);
        assertThatThrownBy(() -> service.myVisitors(31)).isInstanceOf(IllegalArgumentException.class);
        service.myVisitors(null);
        verify(store).entriesForUnits(eq(db), eq(Set.of(UNIT)), isNull(), any(), eq(500));
    }
}
