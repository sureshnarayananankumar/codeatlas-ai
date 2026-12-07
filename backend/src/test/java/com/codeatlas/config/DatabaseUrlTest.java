package com.codeatlas.config;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DatabaseUrlTest {

    @Test
    void convertsNeonStyleUrl() {
        DatabaseUrl.Jdbc j = DatabaseUrl.fromProviderUrl(
                "postgresql://app_owner:p%40ss+w0rd@ep-cool-name-123.us-west-2.aws.neon.tech/codeatlas?sslmode=require&channel_binding=require");
        assertEquals("jdbc:postgresql://ep-cool-name-123.us-west-2.aws.neon.tech/codeatlas?sslmode=require", j.url());
        assertEquals("app_owner", j.username());
        assertEquals("p@ss+w0rd", j.password());
    }

    @Test
    void keepsPortAndDefaultsDatabase() {
        DatabaseUrl.Jdbc j = DatabaseUrl.fromProviderUrl("postgres://u:pw@db.internal:6543");
        assertEquals("jdbc:postgresql://db.internal:6543/postgres", j.url());
        assertEquals("pw", j.password());
    }

    @Test
    void leavesJdbcUrlsAndBlankAlone() {
        assertNull(DatabaseUrl.fromProviderUrl("jdbc:postgresql://localhost:5432/codeatlas"));
        assertNull(DatabaseUrl.fromProviderUrl(" "));
        assertTrue(DatabaseUrl.springProperties(null).isEmpty());
    }
}
