package com.jannetai.backend.society.workforce;

import com.jannetai.backend.society.workforce.WorkforceRules.Geofence;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class WorkforceRulesTest {

    @Test
    void distanceIsInMetres() {
        // About 111 m per 0.001 degree of latitude.
        assertThat(WorkforceRules.distanceMeters(26.8467, 80.9462, 26.8477, 80.9462)).isBetween(105d, 116d);
        assertThat(WorkforceRules.distanceMeters(26.8467, 80.9462, 26.8467, 80.9462)).isZero();
    }

    @Test
    void theBoundaryAllowsForGpsError() {
        Geofence fence = new Geofence(26.8467, 80.9462, 300);
        assertThat(fence.contains(26.8467, 80.9462)).isTrue();
        assertThat(fence.contains(26.8467 + 0.0030, 80.9462)).as("about 333 m: inside the 50 m margin").isTrue();
        assertThat(fence.contains(26.8467 + 0.0040, 80.9462)).as("about 444 m").isFalse();
    }

    @Test
    void inputsAreChecked() {
        assertThatThrownBy(() -> WorkforceRules.latitude(91d)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> WorkforceRules.longitude(null)).isInstanceOf(IllegalArgumentException.class);
        assertThat(WorkforceRules.radius(null)).isEqualTo(WorkforceRules.DEFAULT_RADIUS_M);
        assertThatThrownBy(() -> WorkforceRules.radius(20)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> WorkforceRules.radius(5000)).isInstanceOf(IllegalArgumentException.class);
        assertThat(WorkforceRules.accuracy(12.6)).isEqualTo(13);
        assertThat(WorkforceRules.accuracy(-1d)).isNull();
        assertThat(WorkforceRules.helperKind(" maid ")).isEqualTo("MAID");
        assertThatThrownBy(() -> WorkforceRules.helperKind("gardener")).isInstanceOf(IllegalArgumentException.class);
        assertThat(WorkforceRules.helperKindLabel("COOK")).isEqualTo("Cook");
    }

    @Test
    void clockIsIndianTime() {
        assertThat(WorkforceRules.clock(LocalDateTime.of(2026, 12, 6, 2, 40))).isEqualTo("8:10 AM");
    }
}
