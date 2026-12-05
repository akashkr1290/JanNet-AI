package com.jannetai.backend.society;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SocietyNamesTest {

    @Test
    void dbNameIsPrefixPlusSlug() {
        assertEquals("jn_soc_demo_greens", SocietyNames.dbNameFor("demo_greens"));
    }

    @Test
    void longestSlugStillFitsMysqlUserNameLimit() {
        String slug = "a" + "b".repeat(23);
        String dbName = SocietyNames.dbNameFor(slug);
        assertTrue(dbName.length() <= 32, "MySQL user names are limited to 32 characters");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "ab", "1abc", "Abc", "abc-def", "abc def", "abc;drop", "abc`x", "a'b",
            "abcdefghijklmnopqrstuvwxy"})
    void rejectsUnsafeOrMalformedSlugs(String slug) {
        assertThrows(IllegalArgumentException.class, () -> SocietyNames.requireValidSlug(slug));
    }

    @Test
    void rejectsNullSlug() {
        assertThrows(IllegalArgumentException.class, () -> SocietyNames.requireValidSlug(null));
    }

    @Test
    void recognisesOnlySocietyDatabaseNames() {
        assertTrue(SocietyNames.isSocietyDbName("jn_soc_demo_greens"));
        assertFalse(SocietyNames.isSocietyDbName("jannet_ai"));
        assertFalse(SocietyNames.isSocietyDbName("mysql"));
        assertFalse(SocietyNames.isSocietyDbName("jn_soc_x"));
        assertFalse(SocietyNames.isSocietyDbName("jn_soc_demo`; DROP DATABASE jannet_ai; --"));
        assertThrows(IllegalArgumentException.class, () -> SocietyNames.requireSocietyDbName("jannet_ai"));
    }
}
