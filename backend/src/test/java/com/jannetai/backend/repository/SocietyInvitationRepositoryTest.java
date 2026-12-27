package com.jannetai.backend.repository;

import com.jannetai.backend.entity.User;
import com.jannetai.backend.entity.enums.Role;
import com.jannetai.backend.entity.enums.UserStatus;
import com.jannetai.backend.society.entity.Society;
import com.jannetai.backend.society.entity.HouseSide;
import com.jannetai.backend.society.entity.MembershipStatus;
import com.jannetai.backend.society.entity.SocietyInvitation;
import com.jannetai.backend.society.entity.SocietyMembership;
import com.jannetai.backend.society.entity.SocietyRole;
import com.jannetai.backend.society.entity.SocietyStatus;
import com.jannetai.backend.society.repository.SocietyInvitationRepository;
import com.jannetai.backend.society.repository.SocietyMembershipRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.test.context.ActiveProfiles;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Staff invitations (V43) against real MySQL: used once, replaced, cancelled, deleted later. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("test")
class SocietyInvitationRepositoryTest {

    private static final String MOBILE = "9876543210";

    @Autowired private TestEntityManager entityManager;
    @Autowired private SocietyInvitationRepository invitations;
    @Autowired private SocietyMembershipRepository memberships;

    private final LocalDateTime now = LocalDateTime.now();
    private User guard;
    private Society society;

    @BeforeEach
    void setUp() {
        User admin = user("9100000011");
        guard = user("9100000012");
        society = entityManager.persistAndFlush(Society.builder().publicId(UUID.randomUUID().toString())
                .name("Invitation Test").slug("invitation_test").dbName("jn_soc_invitation_test")
                .status(SocietyStatus.ACTIVE).createdBy(admin).build());
    }

    private User user(String mobile) {
        return entityManager.persistAndFlush(User.builder().fullName("Person").mobileNumber(mobile)
                .passwordHash("hash").role(Role.CITIZEN).reputationScore(100).status(UserStatus.ACTIVE)
                .failedLoginCount(0).build());
    }

    private SocietyInvitation invite(char hash, SocietyRole role, LocalDateTime expiresAt) {
        return entityManager.persistAndFlush(SocietyInvitation.builder().publicId(UUID.randomUUID().toString())
                .society(society).role(role).mobileNumber(MOBILE).codeHash(String.valueOf(hash).repeat(64))
                .expiresAt(expiresAt).build());
    }

    private List<Long> open() {
        return invitations.findOpen(society.getSocietyId(), now).stream()
                .map(SocietyInvitation::getInvitationId).toList();
    }

    @Test
    void anInvitationIsUsedOnlyOnceAndNotAfterItsEnd() {
        SocietyInvitation current = invite('a', SocietyRole.GUARD, now.plusHours(48));
        SocietyInvitation ended = invite('b', SocietyRole.WORKER, now.minusHours(1));
        assertThat(open()).containsExactly(current.getInvitationId());

        assertThat(invitations.accept(current.getInvitationId(), guard, now)).isEqualTo(1);
        assertThat(invitations.accept(current.getInvitationId(), guard, now)).isZero();
        assertThat(invitations.accept(ended.getInvitationId(), guard, now)).isZero();
        assertThat(open()).isEmpty();

        entityManager.clear();
        SocietyInvitation used = invitations.findByCodeHash("a".repeat(64)).orElseThrow();
        assertThat(used.getAcceptedBy().getUserId()).isEqualTo(guard.getUserId());
        assertThat(used.isOpen(now)).isFalse();
    }

    @Test
    void aNewLinkReplacesTheOneForTheSameRoleAndCancellingWorksOnce() {
        SocietyInvitation asGuard = invite('a', SocietyRole.GUARD, now.plusHours(48));
        SocietyInvitation asWorker = invite('b', SocietyRole.WORKER, now.plusHours(48));
        assertThat(invitations.cancelEarlier(society.getSocietyId(), MOBILE, SocietyRole.GUARD, "", now)).isEqualTo(1);
        assertThat(open()).containsExactly(asWorker.getInvitationId());
        assertThat(invitations.accept(asGuard.getInvitationId(), guard, now)).isZero();

        assertThat(invitations.cancel(society.getSocietyId() + 1, asWorker.getPublicId(), now)).isZero();
        assertThat(invitations.cancel(society.getSocietyId(), asWorker.getPublicId(), now)).isEqualTo(1);
        assertThat(invitations.cancel(society.getSocietyId(), asWorker.getPublicId(), now)).isZero();
    }

    @Test
    void flatInvitationsAreSeparateFromStaffOnes() {
        SocietyInvitation staff = invite('a', SocietyRole.GUARD, now.plusHours(48));
        String unit = UUID.randomUUID().toString();
        SocietyInvitation home = entityManager.persistAndFlush(SocietyInvitation.builder()
                .publicId(UUID.randomUUID().toString()).society(society).role(SocietyRole.FAMILY).unitPublicId(unit)
                .unitLabel("A-101").familyOf(HouseSide.OWNER).mobileNumber(MOBILE).codeHash("c".repeat(64))
                .invitedBy(guard).expiresAt(now.plusHours(48)).build());
        assertThat(open()).containsExactly(staff.getInvitationId());
        assertThat(invitations.findOpenForUnits(society.getSocietyId(), List.of(unit), now)).hasSize(1);
        assertThat(invitations.cancel(society.getSocietyId(), home.getPublicId(), now)).isZero();
        assertThat(invitations.cancelEarlier(society.getSocietyId(), MOBILE, SocietyRole.FAMILY, "other", now)).isZero();
        assertThat(invitations.cancelEarlier(society.getSocietyId(), MOBILE, SocietyRole.FAMILY, unit, now)).isEqualTo(1);
        assertThat(invitations.cancelSentBy(society.getSocietyId(), unit, guard.getUserId(), now)).isZero();
        assertThat(invitations.cancelById(home.getInvitationId(), now)).isZero();
    }

    @Test
    void theHouseholdQueriesWork() {
        String unit = UUID.randomUUID().toString();
        SocietyMembership owner = member(SocietyRole.OWNER, unit, null, null);
        SocietyMembership tenant = member(SocietyRole.TENANT, unit, null, LocalDate.now().minusDays(1));
        SocietyMembership tenantsFamily = member(SocietyRole.FAMILY, unit, HouseSide.TENANT, null);
        assertThat(memberships.findStaysEndedBefore(MembershipStatus.APPROVED, LocalDate.now()))
                .extracting(SocietyMembership::getPublicId).contains(tenant.getPublicId());
        assertThat(memberships.setOwnersHome(society.getSocietyId(), unit, false, now)).isEqualTo(1);
        assertThat(memberships.findById(owner.getMembershipId()).orElseThrow().isLivesHere()).isFalse();
        assertThat(memberships.findById(tenantsFamily.getMembershipId()).orElseThrow().isLivesHere()).isTrue();
    }

    private SocietyMembership member(SocietyRole role, String unit, HouseSide familyOf, LocalDate stayUntil) {
        return entityManager.persistAndFlush(SocietyMembership.builder().publicId(UUID.randomUUID().toString())
                .society(society).user(guard).role(role).status(MembershipStatus.APPROVED).unitPublicId(unit)
                .unitLabel("A-101").familyOf(familyOf).stayUntil(stayUntil).build());
    }

    @Test
    void invitationsThatEndedLongAgoAreDeleted() {
        invite('a', SocietyRole.GUARD, now.minusDays(31));
        SocietyInvitation recent = invite('b', SocietyRole.WORKER, now.minusDays(29));
        assertThat(invitations.deleteEndedBefore(now.minusDays(30))).isEqualTo(1);
        entityManager.clear();
        assertThat(invitations.findById(recent.getInvitationId())).isPresent();
    }
}
