package com.jannetai.backend.society.helpdesk;

import com.jannetai.backend.society.SocietyJdbc;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import java.time.LocalDateTime;
import java.util.List;
import java.util.function.Function;

import static com.jannetai.backend.society.helpdesk.HelpdeskServiceTest.ME;
import static com.jannetai.backend.society.helpdesk.HelpdeskServiceTest.row;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class HelpdeskSweepTest {

    static final String DB = "jn_soc_demo_greens";

    @Mock SocietyJdbc societyJdbc;
    @Mock NamedParameterJdbcTemplate db;
    @Mock HelpdeskStore store;

    HelpdeskSweep sweep;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        sweep = new HelpdeskSweep(societyJdbc, store, 3);
        when(societyJdbc.forDatabase(DB)).thenReturn(db);
        when(societyJdbc.inTransaction(eq(DB), any())).thenAnswer(inv ->
                ((Function<NamedParameterJdbcTemplate, Object>) inv.getArgument(1)).apply(db));
    }

    @Test
    void overdueComplaintIsEscalatedOnceAndOldFixIsClosed() {
        LocalDateTime now = LocalDateTime.of(2026, 12, 5, 10, 0);
        when(store.overdue(db, now)).thenReturn(List.of(row(HelpdeskStatus.ASSIGNED, ME, 55L)));
        when(store.resolvedBefore(db, now.minusDays(3))).thenReturn(List.of(row(HelpdeskStatus.RESOLVED, ME, 55L)));
        when(store.update(eq(db), anyLong(), any(), anyString(), any())).thenReturn(true);

        HelpdeskSweep.Result result = sweep.run(DB, now);

        assertThat(result.escalated()).hasSize(1);
        assertThat(result.autoClosed()).hasSize(1);
        verify(store).insertEvent(eq(db), eq(42L), eq(null), eq("SYSTEM"), eq("ESCALATED"), eq(HelpdeskStatus.ASSIGNED),
                eq(HelpdeskStatus.ASSIGNED), anyString(), eq(now));
        verify(store).insertEvent(eq(db), eq(42L), eq(null), eq("SYSTEM"), eq("AUTO_CLOSED"), eq(HelpdeskStatus.RESOLVED),
                eq(HelpdeskStatus.CLOSED), anyString(), eq(now));
    }

    @Test
    void residentActingFirstWins() {
        LocalDateTime now = LocalDateTime.of(2026, 12, 5, 10, 0);
        when(store.overdue(db, now)).thenReturn(List.of());
        when(store.resolvedBefore(db, now.minusDays(3))).thenReturn(List.of(row(HelpdeskStatus.RESOLVED, ME, 55L)));
        when(store.update(eq(db), anyLong(), any(), anyString(), any())).thenReturn(false);

        HelpdeskSweep.Result result = sweep.run(DB, now);

        assertThat(result.autoClosed()).isEmpty();
        verify(store, never()).insertEvent(any(), anyLong(), any(), anyString(), anyString(), any(), any(), any(), any());
    }
}
