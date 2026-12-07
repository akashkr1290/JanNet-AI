package com.jannetai.backend.society.gate;

import com.jannetai.backend.repository.UserRepository;
import com.jannetai.backend.society.SocietyAlerts;
import com.jannetai.backend.society.SocietyContext;
import com.jannetai.backend.society.SocietyContext.CurrentSociety;
import com.jannetai.backend.society.SocietyJdbc;
import com.jannetai.backend.society.audit.SocietyAudit;
import com.jannetai.backend.society.entity.SocietyRole;
import com.jannetai.backend.society.gate.GateStore.BlockRow;
import com.jannetai.backend.society.gate.GateStore.UnitRef;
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
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class BlocklistServiceTest {

    static final String UNIT = "11111111-1111-1111-1111-111111111111";

    @Mock SocietyJdbc societyJdbc;
    @Mock NamedParameterJdbcTemplate db;
    @Mock GateStore store;
    @Mock GateMedia media;
    @Mock SocietyMembershipRepository membershipRepository;
    @Mock UserRepository userRepository;
    @Mock SocietyAlerts alerts;
    @Mock SocietyAudit audit;

    BlocklistService service;
    GateService gate;

    @BeforeEach
    void setUp() {
        GateAccess access = new GateAccess(membershipRepository, userRepository);
        service = new BlocklistService(societyJdbc, store, access, audit);
        gate = new GateService(societyJdbc, store, media, access, alerts);
        when(societyJdbc.current()).thenReturn(db);
        when(store.findActiveBlock(eq(db), anyString())).thenAnswer(inv -> Optional.of(block()));
    }

    @AfterEach
    void clear() {
        SocietyContext.clear();
    }

    static void enterAs(long userId, SocietyRole... roles) {
        SocietyContext.set(new CurrentSociety(1L, "soc-public-id", "Demo Greens", "jn_soc_demo_greens", userId,
                Set.of(roles)));
    }

    static BlockRow block() {
        return new BlockRow(4L, "66666666-6666-6666-6666-666666666666", "Raju", "9123456780", "UP32AB1234",
                "Stole a cycle", 1L, LocalDateTime.now());
    }

    @Test
    void adminBlocksANumber() {
        enterAs(1L, SocietyRole.SOCIETY_ADMIN);
        var r = service.add(" Raju ", "+91 91234 56780", "up32ab1234", "Stole a cycle");
        ArgumentCaptor<BlockRow> saved = ArgumentCaptor.forClass(BlockRow.class);
        verify(store).insertBlock(eq(db), saved.capture());
        assertThat(saved.getValue().phone()).isEqualTo("9123456780");
        assertThat(saved.getValue().vehiclePlate()).isEqualTo("UP32AB1234");
        assertThat(saved.getValue().personName()).isEqualTo("Raju");
        assertThat(r.vehicleDisplay()).isEqualTo("UP 32 AB 1234");
    }

    @Test
    void needsANumberAndAReason() {
        enterAs(1L, SocietyRole.SOCIETY_ADMIN);
        assertThatThrownBy(() -> service.add("Raju", null, null, "Stole a cycle")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.add("Raju", "9123456780", null, " ")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void guardsSeeButCannotChangeTheList() {
        enterAs(5L, SocietyRole.GUARD);
        service.list();
        assertThatThrownBy(() -> service.add(null, "9123456780", null, "Fights"))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(e -> ((ResponseStatusException) e).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        verify(store, never()).insertBlock(any(), any());
    }

    @Test
    void blockedVisitorCannotBeLogged() {
        enterAs(5L, SocietyRole.GUARD);
        when(store.unit(db, UNIT)).thenReturn(Optional.of(new UnitRef(UNIT, "A-101", true)));
        when(store.matchingBlock(db, "9123456780", null)).thenReturn(Optional.of(block()));
        assertThatThrownBy(() -> gate.logVisitor("GUEST", "Raju", "9123456780", 1, null, null, null, UNIT, null))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("Stole a cycle");
        verify(store, never()).insertEntry(any(), any());
    }

    @Test
    void residentsCannotSeeTheList() {
        enterAs(7L, SocietyRole.OWNER);
        assertThatThrownBy(() -> service.list())
                .isInstanceOf(ResponseStatusException.class)
                .extracting(e -> ((ResponseStatusException) e).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }
}
