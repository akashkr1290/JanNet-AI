package com.jannetai.backend.society.gate;

import com.jannetai.backend.society.entity.SocietyRole;
import com.jannetai.backend.society.gate.dto.GateActions;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.EnumSet;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GateRulesTest {

    @Test
    void numberHasFourDigitsAtLeast() {
        assertThat(GateRules.number(7)).isEqualTo("GE-0007");
        assertThat(GateRules.number(12345)).isEqualTo("GE-12345");
    }

    @Test
    void platesAreStoredWithoutSpacesInCapitals() {
        assertThat(GateRules.cleanPlate(" up 32-ab 1234 ")).isEqualTo("UP32AB1234");
        assertThat(GateRules.cleanPlate("")).isNull();
        assertThat(GateRules.cleanPlate(null)).isNull();
        assertThatThrownBy(() -> GateRules.cleanPlate("A1")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> GateRules.cleanPlate("UP32AB12345678")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void platesAreShownWithSpaces() {
        assertThat(GateRules.displayPlate("UP32AB1234")).isEqualTo("UP 32 AB 1234");
        assertThat(GateRules.displayPlate("MH12A1234")).isEqualTo("MH 12 A 1234");
        assertThat(GateRules.displayPlate("22BH1234AB")).isEqualTo("22 BH 1234 AB");
        assertThat(GateRules.displayPlate("TEMP12")).isEqualTo("TEMP12");
    }

    @Test
    void mobileNumbersBecomeTenDigits() {
        assertThat(GateRules.cleanPhone("+91 98765 43210")).isEqualTo("9876543210");
        assertThat(GateRules.cleanPhone("09876543210")).isEqualTo("9876543210");
        assertThat(GateRules.cleanPhone(" ")).isNull();
        assertThatThrownBy(() -> GateRules.cleanPhone("12345")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> GateRules.cleanPhone("5876543210")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void visitorKindsAndCounts() {
        assertThat(GateRules.cleanKind(" delivery ")).isEqualTo("DELIVERY");
        assertThatThrownBy(() -> GateRules.cleanKind("RESIDENT")).isInstanceOf(IllegalArgumentException.class);
        assertThat(GateRules.cleanCount(null)).isEqualTo(1);
        assertThatThrownBy(() -> GateRules.cleanCount(21)).isInstanceOf(IllegalArgumentException.class);
        assertThat(GateRules.cleanVehicleType("bike", true)).isEqualTo("BIKE");
        assertThat(GateRules.cleanVehicleType(null, false)).isNull();
        assertThatThrownBy(() -> GateRules.cleanName(" A ", "Visitor name")).isInstanceOf(IllegalArgumentException.class);
        assertThat(GateRules.cleanName("  Ravi   Kumar ", "Visitor name")).isEqualTo("Ravi Kumar");
    }

    @Test
    void codesHaveSixDigits() {
        for (int i = 0; i < 50; i++) {
            assertThat(GateRules.newCode()).matches("^[0-9]{6}$");
        }
    }

    @Test
    void anIndianDayStartsAtEighteenThirtyUtcTheDayBefore() {
        LocalDateTime[] day = GateRules.dayInUtc(LocalDate.of(2026, 12, 6));
        assertThat(day[0]).isEqualTo(LocalDateTime.of(2026, 12, 5, 18, 30));
        assertThat(day[1]).isEqualTo(LocalDateTime.of(2026, 12, 6, 18, 30));
        assertThat(GateRules.indianDate(LocalDateTime.of(2026, 12, 5, 19, 0))).isEqualTo(LocalDate.of(2026, 12, 6));
    }

    @Test
    void wrongStatusIsAConflict() {
        assertThatThrownBy(() -> GateRules.requireStatus(GateStatus.LEFT, EnumSet.of(GateStatus.INSIDE), "mark the exit of"))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("left");
    }

    @Test
    void deskRoles() {
        assertThat(GateRules.isDesk(Set.of(SocietyRole.GUARD))).isTrue();
        assertThat(GateRules.isDesk(Set.of(SocietyRole.SOCIETY_ADMIN))).isTrue();
        assertThat(GateRules.isDesk(Set.of(SocietyRole.OWNER, SocietyRole.MAINTENANCE))).isFalse();
    }

    @Test
    void residentAnswersAndGuardCallsOnlyAfterTwoMinutes() {
        GateActions resident = GateRules.actionsFor(GateStatus.WAITING, "DELIVERY", true, false, 10);
        assertThat(resident.canApprove()).isTrue();
        assertThat(resident.canLeaveAtGate()).isTrue();
        assertThat(resident.canLetIn()).isFalse();

        GateActions guardEarly = GateRules.actionsFor(GateStatus.WAITING, "GUEST", false, true, 30);
        assertThat(guardEarly.canCallFlat()).isFalse();
        assertThat(guardEarly.canKeepParcel()).isFalse();
        assertThat(guardEarly.canApprove()).isFalse();
        GateActions guardLate = GateRules.actionsFor(GateStatus.WAITING, "GUEST", false, true, 120);
        assertThat(guardLate.canCallFlat()).isTrue();

        assertThat(GateRules.actionsFor(GateStatus.INSIDE, "GUEST", true, true, 0).canMarkExit()).isTrue();
        assertThat(GateRules.actionsFor(GateStatus.INSIDE, "GUEST", true, false, 0).canMarkExit()).isFalse();
        assertThat(GateRules.actionsFor(GateStatus.PARCEL_AT_GATE, "DELIVERY", false, true, 0).canMarkCollected()).isTrue();
    }
}
