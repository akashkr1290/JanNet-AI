package com.jannetai.backend.society;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SocietyCredentialsTest {

    private static final String SECRET = "test-only-society-credential-secret-32-bytes-plus";

    private static SocietyCredentials credentials(String secret) {
        SocietyProperties properties = new SocietyProperties();
        properties.setCredentialSecret(secret);
        return new SocietyCredentials(properties);
    }

    @Test
    void sameDatabaseAlwaysGetsTheSamePassword() {
        SocietyCredentials credentials = credentials(SECRET);
        assertEquals(credentials.passwordFor("jn_soc_demo_greens"), credentials.passwordFor("jn_soc_demo_greens"));
    }

    @Test
    void eachDatabaseGetsADifferentPassword() {
        SocietyCredentials credentials = credentials(SECRET);
        assertNotEquals(credentials.passwordFor("jn_soc_demo_greens"), credentials.passwordFor("jn_soc_demo_villas"));
    }

    @Test
    void differentSecretGivesDifferentPassword() {
        String a = credentials(SECRET).passwordFor("jn_soc_demo_greens");
        String b = credentials(SECRET + "x").passwordFor("jn_soc_demo_greens");
        assertNotEquals(a, b);
    }

    @Test
    void passwordIsSafeForQuotedDdlAndStrong() {
        String password = credentials(SECRET).passwordFor("jn_soc_demo_greens");
        assertTrue(password.matches("^[A-Za-z0-9_-]{40,}$"), password);
        assertFalse(password.contains("'"));
        assertTrue(password.chars().anyMatch(Character::isUpperCase));
        assertTrue(password.chars().anyMatch(Character::isLowerCase));
        assertTrue(password.chars().anyMatch(Character::isDigit));
    }

    @Test
    void usernameIsTheDatabaseName() {
        assertEquals("jn_soc_demo_greens", credentials(SECRET).usernameFor("jn_soc_demo_greens"));
    }

    @Test
    void refusesNonSocietyDatabases() {
        assertThrows(IllegalArgumentException.class, () -> credentials(SECRET).passwordFor("jannet_ai"));
    }

    @Test
    void refusesMissingOrShortSecret() {
        assertThrows(IllegalStateException.class, () -> credentials(null).passwordFor("jn_soc_demo_greens"));
        assertThrows(IllegalStateException.class, () -> credentials("too-short").passwordFor("jn_soc_demo_greens"));
    }

    @Test
    void configuredOnlyWithProvisionerAndStrongSecret() {
        SocietyProperties properties = new SocietyProperties();
        assertFalse(properties.isConfigured());
        properties.setCredentialSecret(SECRET);
        assertFalse(properties.isConfigured());
        properties.setProvisionerUsername("root");
        assertTrue(properties.isConfigured());
        properties.setCredentialSecret("short");
        assertFalse(properties.isConfigured());
    }

    @Test
    void jdbcUrlPointsAtTheGivenDatabase() {
        SocietyProperties properties = new SocietyProperties();
        properties.setDbHost("mysql");
        properties.setDbPort(3306);
        properties.setDbUrlOptions("useSSL=false");
        assertEquals("jdbc:mysql://mysql:3306/jn_soc_demo_greens?useSSL=false",
                properties.jdbcUrl("jn_soc_demo_greens"));
    }
}
