package com.jannetai.backend.society.gate;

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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class GateSweepTest {

    static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 6, 6, 0);

    @Mock SocietyJdbc societyJdbc;
    @Mock NamedParameterJdbcTemplate db;
    @Mock GateStore store;
    @Mock GateMedia media;

    @BeforeEach
    void setUp() {
        when(societyJdbc.forDatabase("jn_soc_demo")).thenReturn(db);
    }

    @Test
    void marksUnansweredExpiresCodesAndDeletesOldRows() {
        when(store.markNoAnswer(db, NOW.minusMinutes(30), NOW)).thenReturn(2);
        when(store.expirePasses(db, NOW)).thenReturn(3);
        when(store.photoKeysBefore(db, NOW.minusDays(90), GateSweep.PHOTOS_PER_RUN)).thenReturn(List.of("k1", "k2"));
        when(media.delete("k1")).thenReturn(true);
        when(media.delete("k2")).thenReturn(false);
        when(store.deleteBefore(db, NOW.minusDays(90))).thenReturn(7);

        GateSweep.Result r = new GateSweep(societyJdbc, store, media, 90, 30).run("jn_soc_demo", NOW);

        assertThat(r).isEqualTo(new GateSweep.Result(2, 3, 1, 7));
        verify(store).clearPhotoKey(db, "k1");
        verify(store, never()).clearPhotoKey(eq(db), eq("k2")); // kept until storage deletes it
    }

    @Test
    void retentionIsConfigurable() {
        new GateSweep(societyJdbc, store, media, 30, 15).run("jn_soc_demo", NOW);
        verify(store).markNoAnswer(db, NOW.minusMinutes(15), NOW);
        verify(store).deleteBefore(db, NOW.minusDays(30));
        verify(media, never()).delete(anyString());
    }

    @Test
    void nonsenseSettingsAreRefusedAtStartup() {
        assertThatThrownBy(() -> new GateSweep(societyJdbc, store, media, 0, 30)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new GateSweep(societyJdbc, store, media, 90, 1)).isInstanceOf(IllegalArgumentException.class);
    }
}
