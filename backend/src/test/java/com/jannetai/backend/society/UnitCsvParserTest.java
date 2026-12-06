package com.jannetai.backend.society;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class UnitCsvParserTest {

    @Test
    void readsHeaderAndAllColumns() {
        UnitCsvParser.Result result = UnitCsvParser.parse("""
                label,block,type,floor
                A-101,Tower A,FLAT,1
                V-1,,villa,
                "S-1", Market ,SHOP,0
                """);
        assertThat(result.ok()).isTrue();
        assertThat(result.rows()).hasSize(3);
        assertThat(result.rows().get(0)).isEqualTo(new UnitCsvParser.Row(2, "A-101", "Tower A", "FLAT", 1));
        assertThat(result.rows().get(1).type()).isEqualTo("VILLA");
        assertThat(result.rows().get(1).floor()).isNull();
        assertThat(result.rows().get(2).label()).isEqualTo("S-1");
        assertThat(result.rows().get(2).block()).isEqualTo("Market");
    }

    @Test
    void labelOnlyLinesWithoutHeaderAreFlats() {
        UnitCsvParser.Result result = UnitCsvParser.parse("101\r\n102\r\n\r\n103");
        assertThat(result.ok()).isTrue();
        assertThat(result.rows()).extracting(UnitCsvParser.Row::label).containsExactly("101", "102", "103");
        assertThat(result.rows()).allSatisfy(r -> assertThat(r.type()).isEqualTo("FLAT"));
    }

    @Test
    void reportsEveryProblemWithItsLine() {
        UnitCsvParser.Result result = UnitCsvParser.parse("""
                label,block,type,floor
                A-101,Tower A,FLAT,1
                a-101,Tower A,FLAT,1
                A-102,Tower A,HOUSE,1
                A-103,Tower A,FLAT,first
                ,Tower A,FLAT,1
                A-104,Tower A,FLAT,1,extra
                """);
        assertThat(result.ok()).isFalse();
        assertThat(result.errors()).containsExactly(
                "Line 3: a-101 appears twice",
                "Line 4: type must be FLAT, VILLA, SHOP or OTHER",
                "Line 5: floor must be a whole number",
                "Line 6: flat number is missing or longer than 40 characters",
                "Line 7: more than 4 columns");
    }

    @Test
    void emptyListIsAnError() {
        assertThat(UnitCsvParser.parse("label,block\n\n").errors()).containsExactly("The list is empty");
    }
}
