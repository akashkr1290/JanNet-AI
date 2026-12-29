package com.jannetai.backend.society;

import com.jannetai.backend.entity.User;
import com.jannetai.backend.entity.enums.Role;
import com.jannetai.backend.service.AuditService;
import com.jannetai.backend.society.dto.JoinSocietyRequest;
import com.jannetai.backend.society.entity.MembershipStatus;
import com.jannetai.backend.society.entity.Society;
import com.jannetai.backend.society.entity.SocietyMembership;
import com.jannetai.backend.society.entity.SocietyRole;
import com.jannetai.backend.society.entity.SocietyStatus;
import com.jannetai.backend.society.repository.SocietyMembershipRepository;
import com.jannetai.backend.society.repository.SocietyRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SocietyDirectoryServiceTest {

    private static final String SOCIETY = "society-public-id";
    private static final String UNIT = "unit-public-id";

    @Mock private SocietyRepository societyRepository;
    @Mock private SocietyMembershipRepository membershipRepository;
    @Mock private SocietyJdbc societyJdbc;
    @Mock private NamedParameterJdbcTemplate societyDb;
    @Mock private AuditService auditService;
    @Mock private SocietyProofService proofService;
    @Mock private SocietyAlerts alerts;

    private SocietyDirectoryService service;

    @BeforeEach
    void setUp() {
        SocietyProperties properties = new SocietyProperties();
        properties.setProvisionerUsername("root");
        properties.setCredentialSecret("test-only-society-credential-secret-32-bytes-plus");
        service = new SocietyDirectoryService(societyRepository, membershipRepository, societyJdbc, properties,
                auditService, proofService, alerts);
    }

    private static Society society(SocietyStatus status) {
        return Society.builder().societyId(5L).publicId(SOCIETY).name("Demo Greens").slug("demo_greens")
                .dbName("jn_soc_demo_greens").status(status).build();
    }

    private static User user() {
        return User.builder().userId(7L).role(Role.CITIZEN).mobileNumber("9999999999").build();
    }

    @Test
    void searchNeedsTwoCharacters() {
        assertThatThrownBy(() -> service.search(" a ")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void searchByPincodeMatchesExactPincode() {
        when(societyRepository.search(eq(SocietyStatus.ACTIVE), eq("%201301%"), eq("201301"), any(Pageable.class)))
                .thenReturn(List.of(society(SocietyStatus.ACTIVE)));
        assertThat(service.search("201301")).singleElement()
                .satisfies(r -> assertThat(r.name()).isEqualTo("Demo Greens"));
    }

    @Test
    void searchTextCannotInjectLikeWildcards() {
        when(societyRepository.search(eq(SocietyStatus.ACTIVE), eq("%demo%"), eq("-"), any(Pageable.class)))
                .thenReturn(List.of());
        assertThat(service.search("De%mo_")).isEmpty();
    }

    @Test
    void joinCreatesAPendingRequestWithTheUnitLabel() {
        when(societyRepository.findByPublicId(SOCIETY)).thenReturn(Optional.of(society(SocietyStatus.ACTIVE)));
        when(societyJdbc.forDatabase("jn_soc_demo_greens")).thenReturn(societyDb);
        when(societyDb.queryForList(anyString(), anyMap(), eq(String.class))).thenReturn(List.of("A-101"));
        when(membershipRepository.save(any(SocietyMembership.class))).thenAnswer(i -> i.getArgument(0));

        var response = service.join(user(), SOCIETY, new JoinSocietyRequest(UNIT, SocietyRole.TENANT, null));

        ArgumentCaptor<SocietyMembership> saved = ArgumentCaptor.forClass(SocietyMembership.class);
        verify(membershipRepository).save(saved.capture());
        assertThat(saved.getValue().getStatus()).isEqualTo(MembershipStatus.PENDING);
        assertThat(saved.getValue().getUnitLabel()).isEqualTo("A-101");
        assertThat(response.status()).isEqualTo(MembershipStatus.PENDING);
        assertThat(response.unitLabel()).isEqualTo("A-101");
        verify(alerts).alertRoles(eq(5L), eq(java.util.Set.of(SocietyRole.SOCIETY_ADMIN)), eq(7L), anyString(),
                org.mockito.ArgumentMatchers.contains("wants to join as tenant of A-101"));
    }

    @Test
    void staffRolesCannotBeRequested() {
        assertThatThrownBy(() -> service.join(user(), SOCIETY, new JoinSocietyRequest(UNIT, SocietyRole.GUARD, null)))
                .isInstanceOf(IllegalArgumentException.class);
        verify(membershipRepository, never()).save(any());
    }

    @Test
    void unknownUnitIsRefused() {
        when(societyRepository.findByPublicId(SOCIETY)).thenReturn(Optional.of(society(SocietyStatus.ACTIVE)));
        when(societyJdbc.forDatabase("jn_soc_demo_greens")).thenReturn(societyDb);
        when(societyDb.queryForList(anyString(), anyMap(), eq(String.class))).thenReturn(List.of());

        assertThatThrownBy(() -> service.join(user(), SOCIETY, new JoinSocietyRequest(UNIT, SocietyRole.OWNER, null)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void duplicateRequestIsRefused() {
        when(societyRepository.findByPublicId(SOCIETY)).thenReturn(Optional.of(society(SocietyStatus.ACTIVE)));
        when(societyJdbc.forDatabase("jn_soc_demo_greens")).thenReturn(societyDb);
        when(societyDb.queryForList(anyString(), anyMap(), eq(String.class))).thenReturn(List.of("A-101"));
        when(membershipRepository.existsBySociety_SocietyIdAndUser_UserIdAndRoleAndUnitPublicIdAndStatusIn(
                eq(5L), eq(7L), eq(SocietyRole.OWNER), eq(UNIT), anyCollection())).thenReturn(true);

        assertThatThrownBy(() -> service.join(user(), SOCIETY, new JoinSocietyRequest(UNIT, SocietyRole.OWNER, null)))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        ex -> assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.CONFLICT));
    }

    @Test
    void suspendedSocietyCannotBeJoined() {
        when(societyRepository.findByPublicId(SOCIETY)).thenReturn(Optional.of(society(SocietyStatus.SUSPENDED)));
        assertThatThrownBy(() -> service.units(SOCIETY, null))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        ex -> assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND));
    }

    @Test
    void onlyTheRequesterCanWithdrawAndOnlyWhilePending() {
        SocietyMembership mine = SocietyMembership.builder().publicId("m1").society(society(SocietyStatus.ACTIVE))
                .user(user()).role(SocietyRole.OWNER).status(MembershipStatus.APPROVED).build();
        when(membershipRepository.findByPublicIdWithSocietyAndUser("m1")).thenReturn(Optional.of(mine));
        assertThatThrownBy(() -> service.cancel(user(), "m1"))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        ex -> assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.CONFLICT));

        User other = User.builder().userId(8L).role(Role.CITIZEN).build();
        assertThatThrownBy(() -> service.cancel(other, "m1"))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        ex -> assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND));
    }

    @Test
    void unitsAreReadFromTheSocietysOwnDatabase() {
        when(societyRepository.findByPublicId(SOCIETY)).thenReturn(Optional.of(society(SocietyStatus.ACTIVE)));
        when(societyJdbc.forDatabase("jn_soc_demo_greens")).thenReturn(societyDb);
        when(societyDb.query(anyString(), anyMap(), any(org.springframework.jdbc.core.RowMapper.class)))
                .thenReturn(List.of());
        assertThat(service.units(SOCIETY, "A-1")).isEmpty();
        verify(societyJdbc).forDatabase("jn_soc_demo_greens");
    }
}
