package com.jannetai.backend.society.gate;

import com.jannetai.backend.entity.User;
import com.jannetai.backend.repository.UserRepository;
import com.jannetai.backend.society.SocietyAlerts;
import com.jannetai.backend.society.SocietyContext;
import com.jannetai.backend.society.SocietyContext.CurrentSociety;
import com.jannetai.backend.society.SocietyJdbc;
import com.jannetai.backend.society.audit.SocietyRateLimiter;
import com.jannetai.backend.society.entity.MembershipStatus;
import com.jannetai.backend.society.entity.SocietyMembership;
import com.jannetai.backend.society.entity.SocietyRole;
import com.jannetai.backend.society.gate.GateStore.NewEntry;
import com.jannetai.backend.society.gate.GateStore.PassRow;
import com.jannetai.backend.society.gate.dto.CreatePassRequest;
import com.jannetai.backend.society.gate.dto.PassResponse;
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
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class VisitorPassServiceTest {

    static final long GUARD = 5L;
    static final long RESIDENT = 7L;
    static final String UNIT = "11111111-1111-1111-1111-111111111111";
    static final String PASS = "44444444-4444-4444-4444-444444444444";

    @Mock SocietyJdbc societyJdbc;
    @Mock NamedParameterJdbcTemplate db;
    @Mock GateStore store;
    @Mock GateService gateService;
    @Mock SocietyMembershipRepository membershipRepository;
    @Mock UserRepository userRepository;
    @Mock SocietyAlerts alerts;
    @Mock SocietyRateLimiter rateLimiter;

    VisitorPassService service;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        service = new VisitorPassService(societyJdbc, store, new GateAccess(membershipRepository, userRepository),
                gateService, alerts, rateLimiter);
        when(societyJdbc.current()).thenReturn(db);
        when(societyJdbc.inTransaction(any())).thenAnswer(inv ->
                ((Function<NamedParameterJdbcTemplate, Object>) inv.getArgument(0)).apply(db));
        User resident = new User();
        resident.setUserId(RESIDENT);
        resident.setFullName("Asha Kumari");
        when(userRepository.findById(RESIDENT)).thenReturn(Optional.of(resident));
        SocietyMembership owner = SocietyMembership.builder().publicId("m-1").role(SocietyRole.OWNER).user(resident)
                .status(MembershipStatus.APPROVED).unitPublicId(UNIT).unitLabel("A-101").build();
        when(membershipRepository.findForUserInSociety(RESIDENT, 1L, MembershipStatus.APPROVED)).thenReturn(List.of(owner));
        when(store.activePassesWithCode(eq(db), anyString())).thenReturn(List.of());
    }

    @AfterEach
    void clear() {
        SocietyContext.clear();
    }

    static void enterAs(long userId, SocietyRole... roles) {
        SocietyContext.set(new CurrentSociety(1L, "soc-public-id", "Demo Greens", "jn_soc_demo_greens", userId,
                Set.of(roles)));
    }

    static PassRow pass(String status, LocalDateTime from, LocalDateTime until) {
        return new PassRow(9L, PASS, "482913", UNIT, "A-101", RESIDENT, "Asha Kumari", "Meera", "GUEST", 2, null,
                from, until, status, null, LocalDateTime.now());
    }

    @Test
    void residentMakesACodeForTheirFlat() {
        enterAs(RESIDENT, SocietyRole.OWNER);
        when(store.findPass(eq(db), anyString())).thenAnswer(inv -> Optional.of(
                pass("ACTIVE", LocalDateTime.of(2026, 12, 6, 12, 30), LocalDateTime.of(2026, 12, 6, 15, 30))));

        java.time.LocalDate day = java.time.LocalDate.now(GateRules.ZONE).plusDays(2);
        PassResponse r = service.create(new CreatePassRequest(UNIT, " Meera ", null, 2, null,
                day.atTime(18, 0), 3, null));

        ArgumentCaptor<PassRow> saved = ArgumentCaptor.forClass(PassRow.class);
        verify(store).insertPass(eq(db), saved.capture());
        assertThat(saved.getValue().code()).matches("^[0-9]{6}$");
        assertThat(saved.getValue().guestName()).isEqualTo("Meera");
        assertThat(saved.getValue().kind()).isEqualTo("GUEST");
        // 6 pm in India is 12:30 UTC
        assertThat(saved.getValue().validFrom()).isEqualTo(day.atTime(12, 30));
        assertThat(saved.getValue().validUntil()).isEqualTo(day.atTime(15, 30));
        assertThat(r.shareText()).contains("Demo Greens, A-101: 482913").contains("06 Dec, 6:00 PM");
    }

    @Test
    void onlyForMyOwnFlat() {
        enterAs(RESIDENT, SocietyRole.OWNER);
        assertThatThrownBy(() -> service.create(new CreatePassRequest("99999999-9999-9999-9999-999999999999", "Meera",
                null, 1, null, null, 3, null)))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(e -> ((ResponseStatusException) e).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void windowIsOneToSeventyTwoHours() {
        enterAs(RESIDENT, SocietyRole.OWNER);
        assertThatThrownBy(() -> service.create(new CreatePassRequest(UNIT, "Meera", null, 1, null, null, 73, null)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.create(new CreatePassRequest(UNIT, "Meera", null, 1, null,
                LocalDateTime.now().plusDays(45), 3, null)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void tooManyWaitingCodes() {
        enterAs(RESIDENT, SocietyRole.OWNER);
        when(store.countActivePassesBy(db, RESIDENT)).thenReturn(VisitorPassService.MAX_ACTIVE_PER_PERSON);
        assertThatThrownBy(() -> service.create(new CreatePassRequest(UNIT, "Meera", null, 1, null, null, 3, null)))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(e -> ((ResponseStatusException) e).getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
    }

    @Test
    void guardLetsTheGuestInAndTheResidentIsTold() {
        enterAs(GUARD, SocietyRole.GUARD);
        LocalDateTime now = LocalDateTime.now();
        when(store.activePassesWithCode(db, "482913")).thenReturn(List.of(pass("ACTIVE", now.minusHours(1), now.plusHours(2))));
        when(store.updateActivePass(eq(db), eq(9L), anyString(), any())).thenReturn(true);

        service.use("482-913", "dl 3c ab 1234");

        ArgumentCaptor<NewEntry> entry = ArgumentCaptor.forClass(NewEntry.class);
        verify(store).insertEntry(eq(db), entry.capture());
        assertThat(entry.getValue().status()).isEqualTo(GateStatus.INSIDE);
        assertThat(entry.getValue().approvedVia()).isEqualTo("PASS");
        assertThat(entry.getValue().passId()).isEqualTo(9L);
        assertThat(entry.getValue().vehiclePlate()).isEqualTo("DL3CAB1234");
        assertThat(entry.getValue().guestCount()).isEqualTo(2);
        verify(alerts).alertUser(eq(RESIDENT), eq("Demo Greens: guest arrived"), eq("Meera came in with your code for A-101."));
    }

    @Test
    void aRegularCodeStaysUsableUntilItsLastDay() {
        enterAs(RESIDENT, SocietyRole.OWNER);
        LocalDateTime now = LocalDateTime.now();
        PassRow regular = new PassRow(9L, PASS, "482913", UNIT, "A-101", RESIDENT, "Asha Kumari", "Maths tutor", "SERVICE",
                1, null, now, now.plusDays(30), "ACTIVE", null, now, true);
        when(store.findPass(eq(db), anyString())).thenReturn(Optional.of(regular));
        PassResponse made = service.create(new CreatePassRequest(UNIT, "Maths tutor", "SERVICE", 1, null, null, null, 30));
        ArgumentCaptor<PassRow> saved = ArgumentCaptor.forClass(PassRow.class);
        verify(store).insertPass(eq(db), saved.capture());
        assertThat(saved.getValue().regular()).isTrue();
        assertThat(saved.getValue().validUntil()).isEqualTo(saved.getValue().validFrom().plusDays(30));
        assertThat(made.shareText()).contains("works every time");
        assertThatThrownBy(() -> service.create(new CreatePassRequest(UNIT, "Tutor", null, 1, null, null, null, 91)))
                .isInstanceOf(IllegalArgumentException.class);

        SocietyContext.clear();
        enterAs(GUARD, SocietyRole.GUARD);
        when(store.activePassesWithCode(db, "482913")).thenReturn(List.of(regular));
        when(store.updateActivePass(eq(db), eq(9L), anyString(), any())).thenReturn(true);
        service.use("482913", null);
        verify(store).updateActivePass(eq(db), eq(9L), eq("used_at = :now"), any());
    }

    @Test
    void codeOutsideItsWindowDoesNotWork() {
        enterAs(GUARD, SocietyRole.GUARD);
        LocalDateTime now = LocalDateTime.now();
        when(store.activePassesWithCode(db, "482913")).thenReturn(List.of(pass("ACTIVE", now.plusHours(3), now.plusHours(5))));
        assertThatThrownBy(() -> service.use("482913", null))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(e -> ((ResponseStatusException) e).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        verify(store, never()).insertEntry(any(), any());
    }

    @Test
    void codeIsUsedOnlyOnce() {
        enterAs(GUARD, SocietyRole.GUARD);
        LocalDateTime now = LocalDateTime.now();
        when(store.activePassesWithCode(db, "482913")).thenReturn(List.of(pass("ACTIVE", now.minusHours(1), now.plusHours(2))));
        when(store.updateActivePass(eq(db), eq(9L), anyString(), any())).thenReturn(false);
        assertThatThrownBy(() -> service.use("482913", null))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(e -> ((ResponseStatusException) e).getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        verify(alerts, never()).alertUser(anyLong(), anyString(), anyString());
    }

    @Test
    void residentsCannotUseCodesAtTheGate() {
        enterAs(RESIDENT, SocietyRole.OWNER);
        assertThatThrownBy(() -> service.use("482913", null))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(e -> ((ResponseStatusException) e).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void onlyTheMakerCancelsAWaitingCode() {
        enterAs(99L, SocietyRole.TENANT);
        LocalDateTime now = LocalDateTime.now();
        when(store.findPass(db, PASS)).thenReturn(Optional.of(pass("ACTIVE", now, now.plusHours(2))));
        assertThatThrownBy(() -> service.cancel(PASS))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(e -> ((ResponseStatusException) e).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);

        SocietyContext.clear();
        enterAs(RESIDENT, SocietyRole.OWNER);
        when(store.findPass(db, PASS)).thenReturn(Optional.of(pass("USED", now, now.plusHours(2))));
        assertThatThrownBy(() -> service.cancel(PASS))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(e -> ((ResponseStatusException) e).getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
    }

    @Test
    void indianTimesAreShownInIndianTime() {
        assertThat(VisitorPassService.shown(LocalDateTime.of(2026, 12, 6, 12, 30))).isEqualTo("06 Dec, 6:00 PM");
        assertThat(VisitorPassService.fromIndianTime(LocalDateTime.of(2026, 12, 6, 18, 0)))
                .isEqualTo(LocalDateTime.of(2026, 12, 6, 12, 30).atOffset(ZoneOffset.UTC).toLocalDateTime());
    }
}
