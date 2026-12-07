package com.codeatlas.admin;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DemoDataSeederTest {

    @Test
    void generatedDemoPasswordFitsBcryptLimitAndIsRandom() {
        String a = DemoDataSeeder.randomPassword();
        assertTrue(a.getBytes(StandardCharsets.UTF_8).length <= 72, "bcrypt accepts at most 72 bytes");
        assertTrue(a.length() >= 60, "at least 360 bits of entropy");
        assertNotEquals(a, DemoDataSeeder.randomPassword());
    }
}
