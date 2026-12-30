package com.jannetai.backend.society;

import com.jannetai.backend.entity.User;
import com.jannetai.backend.entity.enums.Role;
import com.jannetai.backend.repository.UserRepository;
import com.jannetai.backend.service.AuditService;
import com.jannetai.backend.society.SocietyContext.CurrentSociety;
import com.jannetai.backend.society.audit.SocietyAudit;
import com.jannetai.backend.society.dto.MemberResponse;
import com.jannetai.backend.society.entity.MembershipStatus;
import com.jannetai.backend.society.entity.ProofType;
import com.jannetai.backend.society.entity.Society;
import com.jannetai.backend.society.entity.SocietyMembership;
import com.jannetai.backend.society.entity.SocietyRole;
import com.jannetai.backend.society.dto.AddStaffRequest;
import com.jannetai.backend.society.entity.HouseSide;
import com.jannetai.backend.society.household.HouseholdMoves;
import com.jannetai.backend.society.repository.SocietyInvitationRepository;
import com.jannetai.backend.society.repository.SocietyMembershipRepository;
import com.jannetai.backend.society.repository.SocietyRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SocietyMemberServiceTest {

    private static final long SOCIETY_ID = 5L;
    private static final long ME = 7L;

    @Mock private SocietyMembershipRepository membershipRepository;
    @Mock private SocietyRepository societyRepository;
    @Mock private UserRepository userRepository;
    @Mock private AuditService auditService;
    @Mock private SocietyProofService proofService;
    @Mock private SocietyInvitationRepository invitationRepository;
    @Mock private SocietyJdbc societyJdbc;
    @Mock private SocietyAlerts alerts;
    @Mock private SocietyAudit societyAudit;
    @Mock private AdminRemovals removals;

    private SocietyMemberService service;

    @BeforeEach
    void setUp() {
        service = new SocietyMemberService(membershipRepository, societyRepository, userRepository, auditService,
                proofService, new HouseholdMoves(membershipRepository, invitationRepository, societyJdbc), alerts,
                societyAudit, removals);
        lenient().when(membershipRepository.saveAndFlush(any(SocietyMembership.class)))
                .thenAnswer(i -> i.getArgument(0));
        lenient().when(userRepository.findById(ME)).thenReturn(Optional.of(user(ME)));
        lenient().when(membershipRepository.save(any(SocietyMembership.class))).thenAnswer(i -> i.getArgument(0));
    }

    @AfterEach
    void clear() {
        SocietyContext.clear();
    }

    private static void enterAs(SocietyRole... roles) {
        SocietyContext.set(new CurrentSociety(SOCIETY_ID, "s", "Demo Greens", "jn_soc_demo_greens", ME,
                Set.of(roles)));
    }

    private static User user(long id) {
        return User.builder().userId(id).role(Role.CITIZEN).fullName("Person " + id).mobileNumber("98765432" + id + "1")
                .build();
    }

    private static SocietyMembership request(String id, long societyId, SocietyRole role, String unit,
                                             MembershipStatus status, long userId) {
        Society society = Society.builder().societyId(societyId).publicId("s" + societyId).build();
        return SocietyMembership.builder().publicId(id).society(society).user(user(userId)).role(role)
                .unitPublicId(unit).unitLabel("A-101").status(status).build();
    }

    @Test
    void adminApprovesAPendingRequest() {
        enterAs(SocietyRole.SOCIETY_ADMIN);
        SocietyMembership request = request("m1", SOCIETY_ID, SocietyRole.OWNER, "u1", MembershipStatus.PENDING, 9L);
        when(membershipRepository.findByPublicIdWithSocietyAndUser("m1")).thenReturn(Optional.of(request));

        assertThatThrownBy(() -> service.approve("m1"))
                .isInstanceOf(ResponseStatusException.class).hasMessageContaining("Ask for a proof first");
        verify(proofService, never()).discard(any());

        request.setProofType(ProofType.ELECTRICITY_BILL);
        request.setProofKey("society/s/proof/m1/a.jpg");
        var result = service.approve("m1");

        verify(proofService).discard(request);
        assertThat(result.status()).isEqualTo(MembershipStatus.APPROVED);
        assertThat(result.mobileLast4()).hasSize(4);
        verify(alerts).alertUser(9L, "Demo Greens: you are in",
                "You were approved as owner of A-101 in Demo Greens. Open MyNivjan to start.");
    }

    @Test
    void requestOfAnotherSocietyIsNotFound() {
        enterAs(SocietyRole.SOCIETY_ADMIN);
        when(membershipRepository.findByPublicIdWithSocietyAndUser("m1")).thenReturn(Optional.of(
                request("m1", 99L, SocietyRole.OWNER, "u1", MembershipStatus.PENDING, 9L)));

        assertThatThrownBy(() -> service.approve("m1"))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        ex -> assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND));
        verify(membershipRepository, never()).save(any());
    }

    @Test
    void ownerDecidesTenantsOfOwnFlatOnly() {
        enterAs(SocietyRole.OWNER);
        when(membershipRepository.findForUserInSociety(ME, SOCIETY_ID, MembershipStatus.APPROVED))
                .thenReturn(List.of(request("mine", SOCIETY_ID, SocietyRole.OWNER, "u1", MembershipStatus.APPROVED, ME)));
        when(membershipRepository.findByPublicIdWithSocietyAndUser("t1")).thenReturn(Optional.of(
                request("t1", SOCIETY_ID, SocietyRole.TENANT, "u1", MembershipStatus.PENDING, 9L)));
        when(membershipRepository.findByPublicIdWithSocietyAndUser("t2")).thenReturn(Optional.of(
                request("t2", SOCIETY_ID, SocietyRole.TENANT, "u2", MembershipStatus.PENDING, 9L)));
        when(membershipRepository.findByPublicIdWithSocietyAndUser("o1")).thenReturn(Optional.of(
                request("o1", SOCIETY_ID, SocietyRole.OWNER, "u1", MembershipStatus.PENDING, 9L)));

        assertThat(service.approve("t1").status()).isEqualTo(MembershipStatus.APPROVED);
        assertThatThrownBy(() -> service.approve("t2"))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        ex -> assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN));
        assertThatThrownBy(() -> service.approve("o1"))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        ex -> assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN));
    }

    @Test
    void alreadyDecidedRequestIsAConflict() {
        enterAs(SocietyRole.SOCIETY_ADMIN);
        when(membershipRepository.findByPublicIdWithSocietyAndUser("m1")).thenReturn(Optional.of(
                request("m1", SOCIETY_ID, SocietyRole.OWNER, "u1", MembershipStatus.REJECTED, 9L)));
        assertThatThrownBy(() -> service.approve("m1"))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        ex -> assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.CONFLICT));
    }

    @Test
    void guardsAndWorkersCannotSeeRequests() {
        enterAs(SocietyRole.GUARD, SocietyRole.WORKER);
        assertThatThrownBy(() -> service.list(null))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        ex -> assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN));
    }

    @Test
    void adminCannotRemoveOwnAdminRole() {
        enterAs(SocietyRole.SOCIETY_ADMIN);
        when(membershipRepository.findByPublicIdWithSocietyAndUser("me")).thenReturn(Optional.of(
                request("me", SOCIETY_ID, SocietyRole.SOCIETY_ADMIN, null, MembershipStatus.APPROVED, ME)));
        assertThatThrownBy(() -> service.remove("me"))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        ex -> assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.CONFLICT));
    }

    @Test
    void adminAddsAnExistingAccountAsGuard() {
        enterAs(SocietyRole.SOCIETY_ADMIN);
        when(userRepository.findByMobileNumber("9876543210")).thenReturn(Optional.of(user(20L)));
        when(membershipRepository.findForUserInSociety(20L, SOCIETY_ID, MembershipStatus.APPROVED))
                .thenReturn(List.of());
        when(societyRepository.getReferenceById(SOCIETY_ID))
                .thenReturn(Society.builder().societyId(SOCIETY_ID).publicId("s").build());

        var result = service.addStaff(new AddStaffRequest("9876543210", SocietyRole.GUARD));

        assertThat(result.role()).isEqualTo(SocietyRole.GUARD);
        assertThat(result.status()).isEqualTo(MembershipStatus.APPROVED);
    }

    @Test
    void staffNeedsAnExistingAccountAndAStaffRole() {
        enterAs(SocietyRole.SOCIETY_ADMIN);
        assertThatThrownBy(() -> service.addStaff(new AddStaffRequest("9876543210", SocietyRole.OWNER)))
                .isInstanceOf(IllegalArgumentException.class);
        when(userRepository.findByMobileNumber("9876543210")).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.addStaff(new AddStaffRequest("9876543210", SocietyRole.WORKER)))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        ex -> assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND));
    }

    @Test
    void onlyTheAdminAddsStaff() {
        enterAs(SocietyRole.OWNER);
        assertThatThrownBy(() -> service.addStaff(new AddStaffRequest("9876543210", SocietyRole.GUARD)))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        ex -> assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN));
    }

    @Test
    void ownerListSeesOnlyTenantAndFamilyRequestsOfOwnFlats() {
        enterAs(SocietyRole.OWNER);
        when(membershipRepository.findForUserInSociety(ME, SOCIETY_ID, MembershipStatus.APPROVED))
                .thenReturn(List.of(request("mine", SOCIETY_ID, SocietyRole.OWNER, "u1", MembershipStatus.APPROVED, ME)));
        when(membershipRepository.findInSocietyForUnits(SOCIETY_ID, MembershipStatus.PENDING, List.of("u1")))
                .thenReturn(List.of(
                        request("t1", SOCIETY_ID, SocietyRole.TENANT, "u1", MembershipStatus.PENDING, 9L),
                        request("o2", SOCIETY_ID, SocietyRole.OWNER, "u1", MembershipStatus.PENDING, 10L)));

        assertThat(service.list(null)).extracting(m -> m.membershipId()).containsExactly("t1");
    }

    @Test
    void aTenantLeavesWithTheFamilyAndAnOwnerCannot() {
        enterAs(SocietyRole.TENANT);
        SocietyMembership tenant = request("t1", SOCIETY_ID, SocietyRole.TENANT, "u1", MembershipStatus.APPROVED, ME);
        SocietyMembership wife = request("f1", SOCIETY_ID, SocietyRole.FAMILY, "u1", MembershipStatus.APPROVED, 8L);
        wife.setFamilyOf(HouseSide.TENANT);
        SocietyMembership owner = request("o1", SOCIETY_ID, SocietyRole.OWNER, "u1", MembershipStatus.APPROVED, 9L);
        lenient().when(membershipRepository.findInSocietyForUnits(eq(SOCIETY_ID), eq(MembershipStatus.APPROVED), any()))
                .thenReturn(List.of(owner, tenant, wife));
        when(membershipRepository.findByPublicIdWithSocietyAndUser("t1")).thenReturn(Optional.of(tenant));
        when(membershipRepository.findByPublicIdWithSocietyAndUser("f1")).thenReturn(Optional.of(wife));

        assertThatThrownBy(() -> service.leave("f1")).as("only my own").isInstanceOf(ResponseStatusException.class);
        service.leave("t1");

        assertThat(tenant.getStatus()).isEqualTo(MembershipStatus.REMOVED);
        assertThat(wife.getStatus()).isEqualTo(MembershipStatus.REMOVED);
        verify(alerts).alertUser(8L, "Demo Greens: access ended", "Your access as family member of A-101 has ended.");
        verify(alerts).alertUsers(List.of(9L), "Demo Greens: A-101", "Person 7 (tenant) left A-101.");

        SocietyMembership mine = request("o2", SOCIETY_ID, SocietyRole.OWNER, "u1", MembershipStatus.APPROVED, ME);
        when(membershipRepository.findByPublicIdWithSocietyAndUser("o2")).thenReturn(Optional.of(mine));
        assertThatThrownBy(() -> service.leave("o2")).hasMessageContaining("Society Admin");
    }

    @Test
    void removingATenantRemovesTheirFamilyAndTheGateAsksTheOwnerAgain() {
        enterAs(SocietyRole.CO_OWNER);
        SocietyMembership tenant = request("t1", SOCIETY_ID, SocietyRole.TENANT, "u1", MembershipStatus.APPROVED, 9L);
        SocietyMembership tenantsFamily = request("f1", SOCIETY_ID, SocietyRole.FAMILY, "u1",
                MembershipStatus.APPROVED, 8L);
        tenantsFamily.setFamilyOf(HouseSide.TENANT);
        SocietyMembership me = request("mine", SOCIETY_ID, SocietyRole.CO_OWNER, "u1", MembershipStatus.APPROVED, ME);
        when(membershipRepository.findForUserInSociety(ME, SOCIETY_ID, MembershipStatus.APPROVED))
                .thenReturn(List.of(me));
        when(membershipRepository.findInSocietyForUnits(SOCIETY_ID, MembershipStatus.APPROVED, Set.of("u1")))
                .thenReturn(List.of(me, tenant, tenantsFamily));
        when(membershipRepository.findByPublicIdWithSocietyAndUser("t1")).thenReturn(Optional.of(tenant));
        when(membershipRepository.findByPublicIdWithSocietyAndUser("f1")).thenReturn(Optional.of(tenantsFamily));

        assertThatThrownBy(() -> service.remove("f1")).as("the tenant's family is the tenant's business")
                .isInstanceOf(ResponseStatusException.class);
        service.remove("t1");

        assertThat(tenant.getStatus()).isEqualTo(MembershipStatus.REMOVED);
        assertThat(tenantsFamily.getStatus()).isEqualTo(MembershipStatus.REMOVED);
        assertThat(me.getStatus()).isEqualTo(MembershipStatus.APPROVED);
        verify(membershipRepository).setOwnersHome(eq(SOCIETY_ID), eq("u1"), eq(true), any());
        verify(invitationRepository).cancelSentBy(eq(SOCIETY_ID), eq("u1"), eq(9L), any());
        verify(societyJdbc).inTransaction(any(), any());
    }

    @Test
    void anApprovedTenantMakesTheFlatRentedOut() {
        enterAs(SocietyRole.OWNER);
        when(membershipRepository.findForUserInSociety(ME, SOCIETY_ID, MembershipStatus.APPROVED))
                .thenReturn(List.of(request("mine", SOCIETY_ID, SocietyRole.OWNER, "u1", MembershipStatus.APPROVED, ME)));
        SocietyMembership tenant = request("t1", SOCIETY_ID, SocietyRole.TENANT, "u1", MembershipStatus.PENDING, 9L);
        when(membershipRepository.findByPublicIdWithSocietyAndUser("t1")).thenReturn(Optional.of(tenant));

        service.approve("t1");

        assertThat(tenant.getHomeSince()).isNotNull();
        verify(membershipRepository).setOwnersHome(eq(SOCIETY_ID), eq("u1"), eq(false), any());
    }

    @Test
    void familyMembersNeedNoProofAndRejectingNeverDoes() {
        enterAs(SocietyRole.SOCIETY_ADMIN);
        when(membershipRepository.findByPublicIdWithSocietyAndUser("f1")).thenReturn(Optional.of(
                request("f1", SOCIETY_ID, SocietyRole.FAMILY, "u1", MembershipStatus.PENDING, 9L)));
        when(membershipRepository.findByPublicIdWithSocietyAndUser("t1")).thenReturn(Optional.of(
                request("t1", SOCIETY_ID, SocietyRole.TENANT, "u1", MembershipStatus.PENDING, 9L)));

        assertThat(service.approve("f1").status()).isEqualTo(MembershipStatus.APPROVED);
        assertThat(service.reject("t1").status()).isEqualTo(MembershipStatus.REJECTED);
    }

    @Test
    void theAdminSeesTheChecksOfEachRequest() {
        enterAs(SocietyRole.SOCIETY_ADMIN);
        SocietyMembership tenant = request("t1", SOCIETY_ID, SocietyRole.TENANT, "u1", MembershipStatus.PENDING, 9L);
        tenant.setProofRequestedAt(LocalDateTime.now());
        tenant.getUser().setEmailVerifiedAt(LocalDateTime.now());
        SocietyMembership family = request("f1", SOCIETY_ID, SocietyRole.FAMILY, "u2", MembershipStatus.PENDING, 8L);
        when(membershipRepository.findInSociety(SOCIETY_ID, MembershipStatus.PENDING))
                .thenReturn(List.of(tenant, family));
        when(membershipRepository.findInSociety(SOCIETY_ID, MembershipStatus.APPROVED)).thenReturn(List.of(
                request("o1", SOCIETY_ID, SocietyRole.OWNER, "u1", MembershipStatus.APPROVED, 3L)));

        var list = service.list(null);

        assertThat(list.get(0).checks())
                .isEqualTo(new MemberResponse.Checks(true, "Person 3", true, null, false, true));
        assertThat(list.get(1).checks()).isEqualTo(new MemberResponse.Checks(false, null, false, null, false, false));
    }

    @Test
    void anotherSocietyAdminGoesOnlyWithASecondYes() {
        enterAs(SocietyRole.SOCIETY_ADMIN);
        SocietyMembership target = request("m9", SOCIETY_ID, SocietyRole.SOCIETY_ADMIN, null, MembershipStatus.APPROVED, 9L);
        SocietyMembership mine = request("m7", SOCIETY_ID, SocietyRole.SOCIETY_ADMIN, null, MembershipStatus.APPROVED, ME);
        SocietyMembership third = request("m8", SOCIETY_ID, SocietyRole.SOCIETY_ADMIN, null, MembershipStatus.APPROVED, 8L);
        when(membershipRepository.findByPublicIdWithSocietyAndUser("m9")).thenReturn(Optional.of(target));

        when(membershipRepository.findInSociety(SOCIETY_ID, MembershipStatus.APPROVED)).thenReturn(List.of(target, mine));
        when(removals.open()).thenReturn(Map.of());
        assertThatThrownBy(() -> service.remove("m9")).hasMessageContaining("Ask the MyNivjan team");

        when(membershipRepository.findInSociety(SOCIETY_ID, MembershipStatus.APPROVED)).thenReturn(List.of(target, mine, third));
        assertThat(service.remove("m9").removalAskedBy()).isEqualTo("Person 7");
        assertThat(target.getStatus()).isEqualTo(MembershipStatus.APPROVED);
        verify(removals).ask("m9", ME, "Person 7");
        verify(alerts).alertUsers(eq(List.of(8L)), any(), any());

        when(removals.open()).thenReturn(Map.of("m9", new AdminRemovals.Asked(ME, "Person 7")));
        service.remove("m9");
        assertThat(target.getStatus()).as("asking twice is not a second yes").isEqualTo(MembershipStatus.APPROVED);

        when(removals.open()).thenReturn(Map.of("m9", new AdminRemovals.Asked(8L, "Person 8")));
        service.remove("m9");
        assertThat(target.getStatus()).isEqualTo(MembershipStatus.REMOVED);
        verify(societyAudit).record("MEMBER_REMOVED", "MEMBER", "m9", "Person 9, Society Admin of A-101");
    }
}
