package com.sfgame.data;

import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;
import net.minecraft.resources.ResourceLocation;

/** Shared validation for SFGame-owned identifiers. */
public final class SFGameId {
    private static final Pattern STANDARD = Pattern.compile("[a-z0-9][a-z0-9_]{0,31}");
    private static final Pattern CLASS = Pattern.compile("[a-z0-9][a-z0-9_]{0,63}");
    private static final Pattern CASE_SENSITIVE = Pattern.compile("[A-Za-z0-9][A-Za-z0-9_]{0,31}");
    private static final Pattern UUID_PATTERN = Pattern.compile(
            "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");

    public static String newUuid() {
        return UUID.randomUUID().toString();
    }

    public static String normalize(String value) {
        return normalize(value, STANDARD, "SFGame");
    }

    public static String normalizeClass(String value) {
        return normalize(value, CLASS, "class");
    }

    public static boolean isValid(String value) {
        return matches(value, STANDARD);
    }

    public static String normalizeCaseSensitive(String value, String type) {
        if (value == null || !CASE_SENSITIVE.matcher(value).matches()) {
            throw new IllegalArgumentException("Invalid " + type + " id: " + value);
        }
        return value;
    }

    public static boolean isValidClass(String value) {
        return matches(value, CLASS);
    }

    public static String normalizeResource(String value) {
        ResourceLocation id = ResourceLocation.tryParse(value == null ? "" : value.toLowerCase(Locale.ROOT));
        if (id == null) throw new IllegalArgumentException("Invalid resource id: " + value);
        return id.toString();
    }

    private static String normalize(String value, Pattern pattern, String type) {
        String normalized = value == null ? "" : value.toLowerCase(Locale.ROOT);
        if (pattern.matcher(normalized).matches()
                || (pattern == STANDARD && UUID_PATTERN.matcher(normalized).matches())) {
            return normalized;
        }
        throw new IllegalArgumentException("Invalid " + type + " id: " + value);
    }

    private static boolean matches(String value, Pattern pattern) {
        if (value == null) return false;
        String normalized = value.toLowerCase(Locale.ROOT);
        return pattern.matcher(normalized).matches()
                || (pattern == STANDARD && UUID_PATTERN.matcher(normalized).matches());
    }

    private SFGameId() {
    }
}
