package com.sfgame.data;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class SFGameIdTest {
    @Test
    void acceptsSingleDigitsAndDigitPrefixedIds() {
        assertTrue(SFGameId.isValid("1"));
        assertTrue(SFGameId.isValid("1a"));
        assertTrue(SFGameId.isValid("1_test"));
        assertTrue(SFGameId.isValidClass("0"));
        assertEquals("1a", SFGameId.normalize("1A"));
    }

    @Test
    void preservesResourceStyleRestrictions() {
        assertFalse(SFGameId.isValid(""));
        assertFalse(SFGameId.isValid("_1"));
        assertFalse(SFGameId.isValid("1-a"));
        assertFalse(SFGameId.isValid("一"));
        assertThrows(IllegalArgumentException.class, () -> SFGameId.normalize("_1"));
    }

    @Test
    void acceptsGeneratedCanonicalUuids() {
        String uuid = SFGameId.newUuid();
        assertTrue(SFGameId.isValid(uuid));
        assertEquals(uuid, SFGameId.normalize(uuid));
        assertEquals(uuid.toLowerCase(java.util.Locale.ROOT),
                SFGameId.normalize(uuid.toLowerCase(java.util.Locale.ROOT)));
        assertTrue(SFGameId.newUuid().matches("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}"));
    }

    @Test
    void caseSensitiveVariantPreservesCaseAndStillRejectsInvalidIds() {
        assertEquals("A", SFGameId.normalizeCaseSensitive("A", "point"));
        assertEquals("a", SFGameId.normalizeCaseSensitive("a", "point"));
        assertEquals("Sector_1", SFGameId.normalizeCaseSensitive("Sector_1", "sector"));
        assertThrows(IllegalArgumentException.class, () -> SFGameId.normalizeCaseSensitive("bad-id", "point"));
        assertThrows(IllegalArgumentException.class, () -> SFGameId.normalizeCaseSensitive("_1", "point"));
    }
}
