package com.jannetai.backend.society;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class UnitLabelGeneratorTest {

    @Test
    void floorsGiveFloorPlusTwoDigitNumber() {
        List<UnitLabelGenerator.Unit> units = UnitLabelGenerator.floors("A-", 1, 12, 4);
        assertThat(units).hasSize(48);
        assertThat(units.get(0)).isEqualTo(new UnitLabelGenerator.Unit("A-101", 1));
        assertThat(units.get(47)).isEqualTo(new UnitLabelGenerator.Unit("A-1204", 12));
    }

    @Test
    void groundFloorIsWrittenG() {
        assertThat(UnitLabelGenerator.floors("B-", 0, 0, 2))
                .extracting(UnitLabelGenerator.Unit::label).containsExactly("B-G01", "B-G02");
    }

    @Test
    void seriesNumbersVillas() {
        List<UnitLabelGenerator.Unit> units = UnitLabelGenerator.series("V-", 1, 40);
        assertThat(units).hasSize(40);
        assertThat(units.get(39).label()).isEqualTo("V-40");
        assertThat(units.get(39).floor()).isNull();
    }

    @Test
    void refusesTooManyOrBadInput() {
        assertThatThrownBy(() -> UnitLabelGenerator.series("V-", 1, 5000))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> UnitLabelGenerator.floors("A-", 5, 1, 4))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> UnitLabelGenerator.floors("A'; DROP", 1, 2, 2))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> UnitLabelGenerator.floors("A-", 1, 2, 0))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
