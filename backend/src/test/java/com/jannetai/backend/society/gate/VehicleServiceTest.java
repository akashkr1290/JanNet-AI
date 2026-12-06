package com.jannetai.backend.society.gate;

import com.jannetai.backend.client.ai.AiPlateReadResult;
import com.jannetai.backend.client.ai.AiServiceCallException;
import com.jannetai.backend.client.ai.AiServiceClient;
import com.jannetai.backend.config.AiServiceProperties;
import com.jannetai.backend.repository.UserRepository;
import com.jannetai.backend.society.SocietyContext;
import com.jannetai.backend.society.SocietyContext.CurrentSociety;
import com.jannetai.backend.society.SocietyJdbc;
import com.jannetai.backend.society.entity.MembershipStatus;
import com.jannetai.backend.society.entity.SocietyMembership;
import com.jannetai.backend.society.entity.SocietyRole;
import com.jannetai.backend.society.gate.GateStore.NewEntry;
import com.jannetai.backend.society.gate.GateStore.VehicleRow;
import com.jannetai.backend.society.gate.dto.PlateReadResponse;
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
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class VehicleServiceTest {

    static final long GUARD = 5L;
    static final long RESIDENT = 7L;
    static final String UNIT = "11111111-1111-1111-1111-111111111111";
    static final String VEHICLE = "55555555-5555-5555-5555-555555555555";

    @Mock SocietyJdbc societyJdbc;
    @Mock NamedParameterJdbcTemplate db;
    @Mock GateStore store;
    @Mock GateService gateService;
    @Mock GateMedia media;
    @Mock AiServiceClient aiServiceClient;
    @Mock SocietyMembershipRepository membershipRepository;
    @Mock UserRepository userRepository;

    AiServiceProperties aiProperties;
    VehicleService service;

    @BeforeEach
    void setUp() {
        aiProperties = new AiServiceProperties();
        aiProperties.setEnabled(true);
        service = new VehicleService(societyJdbc, store, new GateAccess(membershipRepository, userRepository),
                gateService, media, aiServiceClient, aiProperties);
        when(societyJdbc.current()).thenReturn(db);
        SocietyMembership owner = SocietyMembership.builder().publicId("m-1").role(SocietyRole.OWNER)
                .status(MembershipStatus.APPROVED).unitPublicId(UNIT).unitLabel("A-101").build();
        when(membershipRepository.findForUserInSociety(RESIDENT, 1L, MembershipStatus.APPROVED)).thenReturn(List.of(owner));
        when(store.insertVehicle(eq(db), any())).thenReturn(true);
        when(store.findVehicle(eq(db), anyString())).thenReturn(Optional.of(vehicle()));
        when(store.insideWithPlate(eq(db), anyString())).thenReturn(Optional.empty());
    }

    @AfterEach
    void clear() {
        SocietyContext.clear();
    }

    static void enterAs(long userId, SocietyRole... roles) {
        SocietyContext.set(new CurrentSociety(1L, "soc-public-id", "Demo Greens", "jn_soc_demo_greens", userId,
                Set.of(roles)));
    }

    static VehicleRow vehicle() {
        return new VehicleRow(3L, VEHICLE, UNIT, "A-101", "UP32AB1234", "CAR", "White Swift", RESIDENT, LocalDateTime.now());
    }

    @Test
    void residentAddsAVehicleOfTheirFlat() {
        enterAs(RESIDENT, SocietyRole.OWNER);
        var r = service.add(UNIT, "up 32 ab 1234", null, "White Swift");
        ArgumentCaptor<VehicleRow> saved = ArgumentCaptor.forClass(VehicleRow.class);
        verify(store).insertVehicle(eq(db), saved.capture());
        assertThat(saved.getValue().plate()).isEqualTo("UP32AB1234");
        assertThat(saved.getValue().vehicleType()).isEqualTo("CAR");
        assertThat(saved.getValue().unitLabel()).isEqualTo("A-101");
        assertThat(r.display()).isEqualTo("UP 32 AB 1234");
    }

    @Test
    void samePlateTwiceIsAConflict() {
        enterAs(RESIDENT, SocietyRole.OWNER);
        when(store.insertVehicle(eq(db), any())).thenReturn(false);
        assertThatThrownBy(() -> service.add(UNIT, "UP32AB1234", "CAR", null))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(e -> ((ResponseStatusException) e).getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
    }

    @Test
    void notMyFlat() {
        enterAs(RESIDENT, SocietyRole.OWNER);
        assertThatThrownBy(() -> service.add("99999999-9999-9999-9999-999999999999", "UP32AB1234", "CAR", null))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(e -> ((ResponseStatusException) e).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void othersCannotRemoveMyVehicle() {
        enterAs(99L, SocietyRole.TENANT);
        when(membershipRepository.findForUserInSociety(99L, 1L, MembershipStatus.APPROVED)).thenReturn(List.of());
        assertThatThrownBy(() -> service.remove(VEHICLE))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(e -> ((ResponseStatusException) e).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        verify(store, never()).deleteVehicle(any(), org.mockito.ArgumentMatchers.anyLong());

        SocietyContext.clear();
        enterAs(1L, SocietyRole.SOCIETY_ADMIN);
        service.remove(VEHICLE);
        verify(store).deleteVehicle(db, 3L);
    }

    @Test
    void registeredVehicleGoesInAndIsWrittenInTheRegister() {
        enterAs(GUARD, SocietyRole.GUARD);
        when(store.findVehicleByPlate(db, "UP32AB1234")).thenReturn(Optional.of(vehicle()));
        service.enter("UP 32 AB 1234");
        ArgumentCaptor<NewEntry> entry = ArgumentCaptor.forClass(NewEntry.class);
        verify(store).insertEntry(eq(db), entry.capture());
        assertThat(entry.getValue().kind()).isEqualTo("RESIDENT");
        assertThat(entry.getValue().status()).isEqualTo(GateStatus.INSIDE);
        assertThat(entry.getValue().approvedVia()).isEqualTo("OWN_VEHICLE");
        assertThat(entry.getValue().unitLabel()).isEqualTo("A-101");
        verify(gateService).checkNotBlocked(db, null, "UP32AB1234");
    }

    @Test
    void unknownVehicleMustBeLoggedAsAVisitor() {
        enterAs(GUARD, SocietyRole.GUARD);
        when(store.findVehicleByPlate(db, "UP32AB1234")).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.enter("UP32AB1234"))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(e -> ((ResponseStatusException) e).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void vehicleAlreadyInsideCannotEnterAgain() {
        enterAs(GUARD, SocietyRole.GUARD);
        when(store.findVehicleByPlate(db, "UP32AB1234")).thenReturn(Optional.of(vehicle()));
        when(store.insideWithPlate(db, "UP32AB1234")).thenReturn(Optional.of(GateServiceTest.row(GateStatus.INSIDE,
                "RESIDENT", LocalDateTime.now())));
        assertThatThrownBy(() -> service.enter("UP32AB1234"))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(e -> ((ResponseStatusException) e).getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
    }

    @Test
    void plateReadFromAPhotoIsChecked() {
        enterAs(GUARD, SocietyRole.GUARD);
        MockMultipartFile photo = new MockMultipartFile("photo", "p.jpg", "image/jpeg", new byte[]{1, 2, 3});
        when(media.validate(photo)).thenReturn(photo);
        when(aiServiceClient.readNumberPlate("AQID")).thenReturn(
                new AiPlateReadResult("FOUND", "UP32AB1234", "UP 32 AB 1234", 0.9, "OCR", "UP 32 AB 1234"));
        when(store.findVehicleByPlate(db, "UP32AB1234")).thenReturn(Optional.of(vehicle()));

        PlateReadResponse r = service.readPlate(photo);

        assertThat(r.readStatus()).isEqualTo("FOUND");
        assertThat(r.check().plate()).isEqualTo("UP32AB1234");
        assertThat(r.check().residentVehicle().unitLabel()).isEqualTo("A-101");
        assertThat(r.check().insideEntry()).isNull();
    }

    @Test
    void aiProblemsLetTheGuardTypeTheNumber() {
        enterAs(GUARD, SocietyRole.GUARD);
        MockMultipartFile photo = new MockMultipartFile("photo", "p.jpg", "image/jpeg", new byte[]{1, 2, 3});
        when(media.validate(photo)).thenReturn(photo);
        when(aiServiceClient.readNumberPlate(anyString())).thenThrow(new AiServiceCallException("AI_SERVICE_UNREACHABLE", "down", null));
        assertThat(service.readPlate(photo).readStatus()).isEqualTo("UNAVAILABLE");

        // doReturn, not when(...): calling the mock inside when() would hit the throwing stub above.
        doReturn(new AiPlateReadResult("NO_PLATE", null, null, 0, "NONE", null))
                .when(aiServiceClient).readNumberPlate(anyString());
        assertThat(service.readPlate(photo).readStatus()).isEqualTo("NO_PLATE");

        aiProperties.setEnabled(false);
        assertThat(service.readPlate(photo).readStatus()).isEqualTo("UNAVAILABLE");
    }
}
