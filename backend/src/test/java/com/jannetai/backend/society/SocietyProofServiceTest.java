package com.jannetai.backend.society;

import com.jannetai.backend.entity.User;
import com.jannetai.backend.entity.enums.Role;
import com.jannetai.backend.repository.UserRepository;
import com.jannetai.backend.service.AuditService;
import com.jannetai.backend.society.SocietyContext.CurrentSociety;
import com.jannetai.backend.society.entity.MembershipStatus;
import com.jannetai.backend.society.entity.ProofType;
import com.jannetai.backend.society.entity.Society;
import com.jannetai.backend.society.entity.SocietyMembership;
import com.jannetai.backend.society.entity.SocietyRole;
import com.jannetai.backend.society.repository.SocietyMembershipRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Who may add and see a resident's proof, and that the file does not stay. */
@ExtendWith(MockitoExtension.class)
class SocietyProofServiceTest {

    private static final long SOCIETY_ID = 5L;
    private static final long ADMIN = 7L;
    private static final long RESIDENT = 9L;

    @Mock private SocietyMembershipRepository membershipRepository;
    @Mock private UserRepository userRepository;
    @Mock private ProofMedia media;
    @Mock private SocietyNotifier notifier;
    @Mock private AuditService auditService;
    @Mock private MultipartFile photo;

    private SocietyProofService service;
    private SocietyMembership request;

    @BeforeEach
    void setUp() {
        service = new SocietyProofService(membershipRepository, userRepository, media, notifier, auditService);
        request = SocietyMembership.builder().membershipId(1L).publicId("m1")
                .society(Society.builder().societyId(SOCIETY_ID).publicId("s").name("Demo Greens").build())
                .user(user(RESIDENT)).role(SocietyRole.TENANT).unitPublicId("u1").unitLabel("A-101")
                .status(MembershipStatus.PENDING).build();
        lenient().when(userRepository.findById(ADMIN)).thenReturn(Optional.of(user(ADMIN)));
        lenient().when(membershipRepository.findByPublicIdWithSocietyAndUser("m1")).thenReturn(Optional.of(request));
        lenient().when(membershipRepository.save(any(SocietyMembership.class))).thenAnswer(i -> i.getArgument(0));
    }

    @AfterEach
    void clear() {
        SocietyContext.clear();
    }

    private static User user(long id) {
        return User.builder().userId(id).role(Role.CITIZEN).fullName("Person " + id).build();
    }

    private static void enterAs(long societyId, SocietyRole... roles) {
        SocietyContext.set(new CurrentSociety(societyId, "s", "Demo Greens", "jn_soc_demo_greens", ADMIN,
                Set.of(roles)));
    }

    private static void assertStatus(Runnable call, HttpStatus status) {
        assertThatThrownBy(call::run).isInstanceOfSatisfying(ResponseStatusException.class,
                ex -> assertThat(ex.getStatusCode()).isEqualTo(status));
    }

    @Test
    void theResidentAddsAndReplacesTheProofOfTheirOwnRequest() {
        when(media.store(photo, "s", "m1")).thenReturn("key-1", "key-2");

        var first = service.add(user(RESIDENT), "m1", ProofType.RENT_AGREEMENT, photo);
        assertThat(first.proofAdded()).isTrue();
        assertThat(first.proofType()).isEqualTo(ProofType.RENT_AGREEMENT);
        verify(notifier, never()).notifyRoles(any(), any(), any(), anyString());

        service.add(user(RESIDENT), "m1", ProofType.ELECTRICITY_BILL, photo);
        verify(media).delete("key-1");
        assertThat(request.getProofKey()).isEqualTo("key-2");
    }

    @Test
    void nobodyElseCanAddAProofAndADecidedRequestTakesNone() {
        assertStatus(() -> service.add(user(8L), "m1", ProofType.RENT_AGREEMENT, photo), HttpStatus.NOT_FOUND);
        request.setStatus(MembershipStatus.APPROVED);
        assertStatus(() -> service.add(user(RESIDENT), "m1", ProofType.RENT_AGREEMENT, photo), HttpStatus.CONFLICT);
        verify(media, never()).store(any(), anyString(), anyString());
    }

    @Test
    void askingNotifiesTheResidentOnceAndThenTheAdmins() {
        enterAs(SOCIETY_ID, SocietyRole.SOCIETY_ADMIN);
        service.ask("m1");
        service.ask("m1");
        verify(notifier, times(1)).notifyUser(eq(RESIDENT), contains("electricity bill for A-101"));

        when(media.store(photo, "s", "m1")).thenReturn("key-1");
        service.add(user(RESIDENT), "m1", ProofType.ELECTRICITY_BILL, photo);
        verify(notifier).notifyRoles(eq(SOCIETY_ID), eq(Set.of(SocietyRole.SOCIETY_ADMIN)), eq(RESIDENT),
                contains("added a proof for A-101"));
        assertStatus(() -> service.ask("m1"), HttpStatus.CONFLICT);
    }

    @Test
    void onlyTheAdminOfThisSocietySeesTheProof() {
        request.setProofKey("key-1");
        request.setProofType(ProofType.RENT_AGREEMENT);

        enterAs(SOCIETY_ID, SocietyRole.OWNER, SocietyRole.GUARD);
        assertStatus(() -> service.view("m1"), HttpStatus.FORBIDDEN);
        enterAs(99L, SocietyRole.SOCIETY_ADMIN);
        assertStatus(() -> service.view("m1"), HttpStatus.NOT_FOUND);
        verify(media, never()).url(anyString());

        enterAs(SOCIETY_ID, SocietyRole.SOCIETY_ADMIN);
        when(media.url("key-1")).thenReturn("/signed");
        assertThat(service.view("m1").url()).isEqualTo("/signed");
        verify(auditService).record(any(User.class), eq("SOCIETY_PROOF_VIEWED"), eq("SOCIETY"), eq(SOCIETY_ID), any());
    }

    @Test
    void theFileGoesWithTheDecisionAndTheSweepRetriesWhenStorageRefuses() {
        request.setProofKey("key-1");
        request.setProofType(ProofType.RENT_AGREEMENT);
        when(media.delete("key-1")).thenReturn(false, true, true);

        service.discard(request);
        assertThat(request.getProofKey()).isEqualTo("key-1");

        when(membershipRepository.findProofsToDelete(eq(MembershipStatus.PENDING), any())).thenReturn(List.of(request));
        new ProofSweepJob(membershipRepository, media).run();
        verify(membershipRepository).clearProofKey(1L, "key-1");

        service.discard(request);
        assertThat(request.getProofKey()).isNull();
        assertThat(request.getProofType()).isEqualTo(ProofType.RENT_AGREEMENT);
    }
}
