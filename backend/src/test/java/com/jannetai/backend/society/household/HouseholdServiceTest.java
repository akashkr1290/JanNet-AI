package com.jannetai.backend.society.household;

import com.jannetai.backend.entity.User;
import com.jannetai.backend.repository.UserRepository;
import com.jannetai.backend.service.AuditService;
import com.jannetai.backend.society.SocietyContext;
import com.jannetai.backend.society.SocietyContext.CurrentSociety;
import com.jannetai.backend.society.SocietyJdbc;
import com.jannetai.backend.society.SocietyNotifier;
import com.jannetai.backend.society.entity.HomeRight;
import com.jannetai.backend.society.entity.HouseSide;
import com.jannetai.backend.society.entity.MembershipStatus;
import com.jannetai.backend.society.entity.Society;
import com.jannetai.backend.society.entity.SocietyMembership;
import com.jannetai.backend.society.entity.SocietyRole;
import com.jannetai.backend.society.gate.GateAccess;
import com.jannetai.backend.society.gate.GateStatus;
import com.jannetai.backend.society.gate.GateStore;
import com.jannetai.backend.society.gate.GateStore.EntryRow;
import com.jannetai.backend.society.household.dto.HouseholdDtos.ActivityResponse;
import com.jannetai.backend.society.household.dto.HouseholdDtos.HomeResponse;
import com.jannetai.backend.society.household.dto.HouseholdDtos.PersonResponse;
import com.jannetai.backend.society.household.dto.HouseholdDtos.Rights;
import com.jannetai.backend.society.repository.SocietyInvitationRepository;
import com.jannetai.backend.society.repository.SocietyMembershipRepository;
import com.jannetai.backend.society.workforce.WorkforceStore;
import com.jannetai.backend.society.workforce.WorkforceStore.HelperRow;
import com.jannetai.backend.society.workforce.WorkforceStore.VisitRow;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** One rented flat: owner 1, co-owner 2, the owner's son 3, tenant 4, the tenant's wife 5. */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class HouseholdServiceTest {

    static final String UNIT = "u1";

    @Mock SocietyMembershipRepository memberships;
    @Mock SocietyInvitationRepository invitations;
    @Mock UserRepository users;
    @Mock SocietyNotifier notifier;
    @Mock AuditService auditService;

    HouseholdService service;
    GateAccess access;
    final Society society = Society.builder().societyId(1L).publicId("s").name("Demo Greens").build();
    final SocietyMembership owner = person(1L, "Asha", SocietyRole.OWNER, null);
    final SocietyMembership coOwner = person(2L, "Bimal", SocietyRole.CO_OWNER, null);
    final SocietyMembership son = person(3L, "Chetan", SocietyRole.FAMILY, HouseSide.OWNER);
    final SocietyMembership tenant = person(4L, "Dev", SocietyRole.TENANT, null);
    final SocietyMembership wife = person(5L, "Esha", SocietyRole.FAMILY, HouseSide.TENANT);

    SocietyMembership person(long id, String name, SocietyRole role, HouseSide familyOf) {
        return SocietyMembership.builder().publicId("m" + id).society(society).role(role).familyOf(familyOf)
                .status(MembershipStatus.APPROVED).unitPublicId(UNIT).unitLabel("A-101")
                .user(User.builder().userId(id).fullName(name).mobileNumber("987654321" + id).build()).build();
    }

    @BeforeEach
    void setUp() {
        service = new HouseholdService(memberships, invitations, users, notifier, auditService);
        access = new GateAccess(memberships, users);
        List<SocietyMembership> all = List.of(owner, coOwner, son, tenant, wife);
        for (SocietyMembership m : List.of(owner, coOwner, son)) {
            m.setLivesHere(false);
        }
        when(memberships.findInSocietyForUnits(1L, MembershipStatus.APPROVED, Set.of(UNIT))).thenReturn(all);
        for (SocietyMembership m : all) {
            Long id = m.getUser().getUserId();
            when(memberships.findForUserInSociety(id, 1L, MembershipStatus.APPROVED)).thenReturn(List.of(m));
            when(memberships.findByPublicIdWithSocietyAndUser(m.getPublicId())).thenReturn(Optional.of(m));
            when(users.findById(id)).thenReturn(Optional.of(m.getUser()));
        }
    }

    @AfterEach
    void clear() {
        SocietyContext.clear();
    }

    CurrentSociety enterAs(SocietyMembership m) {
        CurrentSociety current = new CurrentSociety(1L, "s", "Demo Greens", "jn_soc_demo_greens",
                m.getUser().getUserId(), Set.of(m.getRole()));
        SocietyContext.set(current);
        return current;
    }

    HomeResponse homeOf(SocietyMembership m) {
        enterAs(m);
        return service.mine().get(0);
    }

    @Test
    void theGateAsksOnlyTheTenantsHouseholdWhileTheFlatIsRentedOut() {
        CurrentSociety current = enterAs(owner);
        assertThat(access.askedAtGate(current, UNIT)).containsExactly(tenant, wife);
        assertThat(access.myHomes(current)).isEmpty();
        assertThatThrownBy(() -> access.requireMyHome(current, UNIT, HomeRight.MANAGE_HELP))
                .hasMessageContaining("rented out");
        assertThat(access.myHomes(enterAs(wife))).containsKey(UNIT);

        wife.setMayAdmit(false);
        assertThat(access.askedAtGate(current, UNIT)).containsExactly(tenant);

        List.of(owner, coOwner, son).forEach(m -> m.setLivesHere(true));
        assertThat(access.askedAtGate(current, UNIT)).containsExactly(owner, coOwner, son);
        assertThat(access.myHomes(enterAs(tenant))).as("the owner lives there and runs the flat").isEmpty();
        assertThatThrownBy(() -> access.requireMyHome(enterAs(tenant), UNIT, HomeRight.MANAGE_HELP))
                .hasMessageContaining("owner lives here");
        LocalDateTime since = LocalDateTime.now();
        owner.setHomeSince(since);
        assertThat(access.myHomes(enterAs(owner))).containsEntry(UNIT, since);
    }

    @Test
    void anOwnerWithoutATenantIsAlwaysAsked() {
        when(memberships.findInSocietyForUnits(1L, MembershipStatus.APPROVED, Set.of(UNIT)))
                .thenReturn(List.of(owner, son));
        assertThat(access.askedAtGate(enterAs(owner), UNIT)).containsExactly(owner, son);
        assertThat(access.myHomes(enterAs(owner))).containsKey(UNIT);
        assertThat(homeOf(owner).rentedOut()).isFalse();
        assertThatThrownBy(() -> service.setRentedOut(UNIT, true)).isInstanceOf(ResponseStatusException.class);
    }

    @Test
    void theOwnerOfARentedFlatLooksAtTheActivityButNobodyElseDoes() {
        SocietyJdbc societyJdbc = mock(SocietyJdbc.class);
        GateStore gateStore = mock(GateStore.class);
        WorkforceStore workforceStore = mock(WorkforceStore.class);
        LocalDateTime at = LocalDateTime.now().minusHours(2);
        when(gateStore.entriesForUnits(any(), eq(Set.of(UNIT)), any(), any(), anyInt())).thenReturn(List.of(
                new EntryRow(1, "e1", "GUEST", "Ravi", "9876500000", 2, "UP32AB1234", "CAR", null, UNIT, "A-101",
                        GateStatus.INSIDE, "APP", null, "photo", 7L, "Gopal", 4L, "Dev", at, null, at, null, null, at)));
        when(workforceStore.helpersForUnits(any(), eq(Set.of(UNIT)))).thenReturn(List.of(
                new HelperRow(4, "h", "Sunita", "9876543210", "MAID", "527318", "ACTIVE", 4L, at)));
        when(workforceStore.visitsBetween(any(), any(), any(), any())).thenReturn(List.of(
                new VisitRow(1, 4, at, "Gopal", at.plusHours(1), "Gopal")));
        when(workforceStore.openVisit(any(), eq(4L))).thenReturn(Optional.empty());
        HouseholdActivityService activity = new HouseholdActivityService(societyJdbc, access, gateStore, workforceStore);

        for (SocietyMembership m : List.of(owner, coOwner)) {
            enterAs(m);
            ActivityResponse seen = activity.of(UNIT, null);
            assertThat(seen.visitors()).singleElement().satisfies(v -> {
                assertThat(v.visitorName()).isEqualTo("Ravi");
                assertThat(v.vehicle()).contains("1234");
                assertThat(v.decidedByName()).isEqualTo("Dev");
            });
            assertThat(seen.helpers()).singleElement().satisfies(h -> assertThat(h.lastOutAt()).isNotNull());
            assertThat(seen.toString()).as("no phone numbers and gate codes").doesNotContain("9876", "527318", "photo");
        }
        assertThatThrownBy(() -> activity.of(UNIT, 31)).isInstanceOf(IllegalArgumentException.class);
        for (SocietyMembership m : List.of(son, tenant, wife)) {
            enterAs(m);
            assertThatThrownBy(() -> activity.of(UNIT, 7)).isInstanceOf(ResponseStatusException.class);
        }
        enterAs(owner);
        assertThatThrownBy(() -> activity.of("other", 7)).isInstanceOf(ResponseStatusException.class);
        List.of(owner, coOwner, son).forEach(m -> m.setLivesHere(true));
        assertThatThrownBy(() -> activity.of(UNIT, 7)).as("then it is under Visitors")
                .isInstanceOf(ResponseStatusException.class);
    }

    @Test
    void whoSeesWhomAndMayChangeWhom() {
        HomeResponse forOwner = homeOf(owner);
        assertThat(forOwner.people()).extracting(PersonResponse::fullName)
                .containsExactly("Asha", "Bimal", "Chetan", "Dev", "Esha");
        assertThat(forOwner.people()).filteredOn(PersonResponse::mayChange).extracting(PersonResponse::fullName)
                .containsExactly("Chetan", "Dev");
        assertThat(forOwner.rentedOut()).isTrue();
        assertThat(forOwner.askedAtGate()).isFalse();
        assertThat(forOwner.mayInvite()).contains(SocietyRole.CO_OWNER);

        assertThat(homeOf(coOwner).mayInvite()).containsExactly(SocietyRole.TENANT, SocietyRole.FAMILY);

        HomeResponse forTenant = homeOf(tenant);
        assertThat(forTenant.people()).extracting(PersonResponse::fullName).containsExactly("Asha", "Bimal", "Dev", "Esha");
        assertThat(forTenant.people()).filteredOn(PersonResponse::mayChange).extracting(PersonResponse::fullName)
                .containsExactly("Esha");
        assertThat(forTenant.mayRentOut()).isFalse();
        assertThat(homeOf(wife).people()).noneMatch(PersonResponse::mayChange);
        assertThat(homeOf(wife).people().get(0).rights()).as("rights of others stay private").isNull();
    }

    @Test
    void forATenantOnlyPayingCanBeSwitched() {
        enterAs(owner);
        service.setRights("m4", new Rights(false, false, false, false));
        assertThat(tenant.isMayPay()).isFalse();
        assertThat(tenant.isMayAdmit()).isTrue();

        enterAs(tenant);
        service.setRights("m5", new Rights(false, true, true, true));
        assertThat(wife.may(HomeRight.ADMIT)).isFalse();
        assertThat(wife.may(HomeRight.PAY)).isTrue();
        assertThatThrownBy(() -> service.setRights("m3", new Rights(true, true, true, true)))
                .isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(() -> service.setRights("m4", new Rights(true, true, true, true)))
                .as("nobody changes their own rights").isInstanceOf(ResponseStatusException.class);
        enterAs(owner);
        assertThatThrownBy(() -> service.setRights("m5", new Rights(true, true, true, true)))
                .isInstanceOf(ResponseStatusException.class);
    }

    @Test
    void rentedOutSwitchAndTheEndOfTheStay() {
        enterAs(tenant);
        assertThatThrownBy(() -> service.setRentedOut(UNIT, false)).isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(() -> service.setStay("m4", null)).isInstanceOf(ResponseStatusException.class);
        enterAs(owner);
        service.setRentedOut(UNIT, true);
        verify(memberships, never()).setOwnersHome(anyLong(), any(), eq(false), any());
        service.setRentedOut(UNIT, false);
        verify(memberships).setOwnersHome(eq(1L), eq(UNIT), eq(true), any());
        verify(notifier).notifyUser(eq(4L), any());

        LocalDate end = LocalDate.now().plusMonths(11);
        service.setStay("m4", end);
        assertThat(tenant.getStayUntil()).isEqualTo(end);
        assertThatThrownBy(() -> service.setStay("m4", LocalDate.now().minusDays(3)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.setStay("m3", end)).isInstanceOf(IllegalArgumentException.class);
    }
}
