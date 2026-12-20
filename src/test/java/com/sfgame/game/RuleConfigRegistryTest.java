package com.sfgame.game;

import com.sfgame.data.MatchRules;
import com.sfgame.data.SFGameSavedData;
import com.sfgame.data.MapSnapshotMode;
import com.sfgame.data.BreakthroughVariant;
import com.sfgame.data.CarrierRestriction;
import com.sfgame.data.DominationBossBar;
import com.sfgame.data.PointActivationStrategy;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class RuleConfigRegistryTest {
    @TempDir Path directory;

    @Test
    void multipleRuleParentsRespectOrder() {
        SFGameSavedData data = new SFGameSavedData();
        RuleConfigRegistry registry = new RuleConfigRegistry(directory);
        assertTrue(registry.reload(data).isEmpty());
        registry.setInt(GameModeRegistry.TEAM_DEATHMATCH, "parent_a", "scoreLimit", 70);
        registry.setInt(GameModeRegistry.TEAM_DEATHMATCH, "parent_a", "timeLimitSeconds", 300);
        registry.setInt(GameModeRegistry.TEAM_DEATHMATCH, "parent_b", "scoreLimit", 80);
        registry.setInt(GameModeRegistry.TEAM_DEATHMATCH, "parent_b", "respawnSeconds", 7);

        registry.setParents(GameModeRegistry.TEAM_DEATHMATCH, "child",
                java.util.List.of("parent_a", "parent_b"));

        MatchRules effective = registry.rules(GameModeRegistry.TEAM_DEATHMATCH, "child",
                data.rules(GameModeRegistry.TEAM_DEATHMATCH));
        assertEquals(70, effective.scoreLimit());
        assertEquals(300, effective.timeLimitSeconds());
        assertEquals(7, effective.respawnSeconds());
        assertEquals(java.util.List.of("parent_a", "parent_b"),
                registry.parents(GameModeRegistry.TEAM_DEATHMATCH, "child"));
        assertTrue(registry.referencesTo(GameModeRegistry.TEAM_DEATHMATCH, "parent_b")
                .contains(GameModeRegistry.TEAM_DEATHMATCH + "/child"));
        RuleConfigRegistry restored = new RuleConfigRegistry(directory);
        assertTrue(restored.reload(data).isEmpty());
        assertEquals(java.util.List.of("parent_a", "parent_b"),
                restored.parents(GameModeRegistry.TEAM_DEATHMATCH, "child"));
    }

    @Test
    void createsProfilesFromLegacyRulesAndPersistsMapOverrides() {
        SFGameSavedData data = new SFGameSavedData();
        data.rules(GameModeRegistry.TEAM_DEATHMATCH).scoreLimit(66);
        RuleConfigRegistry registry = new RuleConfigRegistry(directory);

        assertTrue(registry.reload(data).isEmpty());
        assertEquals(66, registry.rules(GameModeRegistry.TEAM_DEATHMATCH, "default",
                data.rules(GameModeRegistry.TEAM_DEATHMATCH)).scoreLimit());

        registry.setInt(GameModeRegistry.TEAM_DEATHMATCH, "arena_a", "scoreLimit", 75);
        registry.setParent(GameModeRegistry.TEAM_DEATHMATCH, "arena_b", "arena_a");
        registry.setInt(GameModeRegistry.TEAM_DEATHMATCH, "arena_b", "timeLimitSeconds", 900);

        RuleConfigRegistry restored = new RuleConfigRegistry(directory);
        assertTrue(restored.reload(data).isEmpty());
        assertEquals(75, restored.rules(GameModeRegistry.TEAM_DEATHMATCH, "arena_b",
                data.rules(GameModeRegistry.TEAM_DEATHMATCH)).scoreLimit());
        assertEquals(900, restored.rules(GameModeRegistry.TEAM_DEATHMATCH, "arena_b",
                data.rules(GameModeRegistry.TEAM_DEATHMATCH)).timeLimitSeconds());
    }

    @Test
    void resetClearsOnlyCurrentMapOverridesAndKeepsItsParent() {
        SFGameSavedData data = new SFGameSavedData();
        RuleConfigRegistry registry = new RuleConfigRegistry(directory);
        assertTrue(registry.reload(data).isEmpty());
        registry.setInt(GameModeRegistry.TEAM_DEATHMATCH, "parent", "scoreLimit", 80);
        registry.setParent(GameModeRegistry.TEAM_DEATHMATCH, "child", "parent");
        registry.setInt(GameModeRegistry.TEAM_DEATHMATCH, "child", "scoreLimit", 90);

        registry.resetMap(GameModeRegistry.TEAM_DEATHMATCH, "child");

        assertEquals("parent", registry.parent(GameModeRegistry.TEAM_DEATHMATCH, "child"));
        assertEquals(80, registry.rules(GameModeRegistry.TEAM_DEATHMATCH, "child",
                data.rules(GameModeRegistry.TEAM_DEATHMATCH)).scoreLimit());
    }

    @Test
    void rejectsMapInheritanceCycles() {
        SFGameSavedData data = new SFGameSavedData();
        RuleConfigRegistry registry = new RuleConfigRegistry(directory);
        assertTrue(registry.reload(data).isEmpty());
        registry.setInt(GameModeRegistry.TEAM_DEATHMATCH, "a", "scoreLimit", 60);
        registry.setInt(GameModeRegistry.TEAM_DEATHMATCH, "b", "scoreLimit", 70);
        registry.setParent(GameModeRegistry.TEAM_DEATHMATCH, "b", "a");

        assertThrows(IllegalArgumentException.class,
                () -> registry.setParent(GameModeRegistry.TEAM_DEATHMATCH, "a", "b"));
    }

    @Test
    void lazilyLoadsCurrentModeWhenGuiMutatesBeforeExplicitReload() {
        SFGameSavedData data = new SFGameSavedData();
        RuleConfigRegistry seed = new RuleConfigRegistry(directory);
        assertTrue(seed.reload(data).isEmpty());

        RuleConfigRegistry lazy = new RuleConfigRegistry(directory);
        lazy.setInt(GameModeRegistry.TEAM_DEATHMATCH, "default", "scoreLimit", 77);

        assertEquals(77, lazy.rules(GameModeRegistry.TEAM_DEATHMATCH, "default",
                data.rules(GameModeRegistry.TEAM_DEATHMATCH)).scoreLimit());
    }

    @Test
    void malformedModeDoesNotUnloadOtherValidProfiles() throws Exception {
        SFGameSavedData data = new SFGameSavedData();
        RuleConfigRegistry seed = new RuleConfigRegistry(directory);
        assertTrue(seed.reload(data).isEmpty());
        Files.writeString(directory.resolve(GameModeRegistry.DOMINATION + ".json"), "{ broken json");

        RuleConfigRegistry registry = new RuleConfigRegistry(directory);
        assertFalse(registry.reload(data).isEmpty());
        registry.setInt(GameModeRegistry.TEAM_DEATHMATCH, "default", "scoreLimit", 88);

        assertEquals(88, registry.rules(GameModeRegistry.TEAM_DEATHMATCH, "default",
                data.rules(GameModeRegistry.TEAM_DEATHMATCH)).scoreLimit());
    }

    @Test
    void snapshotModeDefaultsToAllowlistAndSupportsMapInheritance() {
        SFGameSavedData data = new SFGameSavedData();
        RuleConfigRegistry registry = new RuleConfigRegistry(directory);
        assertTrue(registry.reload(data).isEmpty());
        assertEquals(MapSnapshotMode.ALLOWLIST, registry.rules(GameModeRegistry.TEAM_DEATHMATCH, "default",
                data.rules(GameModeRegistry.TEAM_DEATHMATCH)).mapSnapshotMode());

        registry.setString(GameModeRegistry.TEAM_DEATHMATCH, "parent", "mapSnapshotMode", "full");
        registry.setParent(GameModeRegistry.TEAM_DEATHMATCH, "child", "parent");

        assertEquals(MapSnapshotMode.FULL, registry.rules(GameModeRegistry.TEAM_DEATHMATCH, "child",
                data.rules(GameModeRegistry.TEAM_DEATHMATCH)).mapSnapshotMode());
        assertThrows(IllegalArgumentException.class, () -> registry.setString(
                GameModeRegistry.TEAM_DEATHMATCH, "child", "mapSnapshotMode", "unknown"));
    }

    @Test
    void blockAllowlistIsJsonBackedAndSupportsTagsAndInheritance() throws Exception {
        SFGameSavedData data = new SFGameSavedData();
        RuleConfigRegistry registry = new RuleConfigRegistry(directory);
        assertTrue(registry.reload(data).isEmpty());

        registry.setStringSet(GameModeRegistry.TEAM_DEATHMATCH, "parent", "mapBlockAllowlist",
                Set.of("minecraft:white_wool", "#minecraft:logs"));
        registry.setParent(GameModeRegistry.TEAM_DEATHMATCH, "child", "parent");

        assertEquals(Set.of("minecraft:white_wool", "#minecraft:logs"),
                registry.rules(GameModeRegistry.TEAM_DEATHMATCH, "child",
                        data.rules(GameModeRegistry.TEAM_DEATHMATCH)).mapBlockAllowlist());
        String json = Files.readString(directory.resolve(GameModeRegistry.TEAM_DEATHMATCH + ".json"));
        assertTrue(json.contains("\"mapBlockAllowlist\""));
        assertTrue(json.contains("\"#minecraft:logs\""));

        RuleConfigRegistry restored = new RuleConfigRegistry(directory);
        assertTrue(restored.reload(data).isEmpty());
        assertEquals(Set.of("minecraft:white_wool", "#minecraft:logs"),
                restored.rules(GameModeRegistry.TEAM_DEATHMATCH, "child",
                        data.rules(GameModeRegistry.TEAM_DEATHMATCH)).mapBlockAllowlist());
    }

    @Test
    void modeOptionsArePerMapRulesAndSupportInheritance() {
        SFGameSavedData data = new SFGameSavedData();
        RuleConfigRegistry registry = new RuleConfigRegistry(directory);
        assertTrue(registry.reload(data).isEmpty());

        registry.setString(GameModeRegistry.DOMINATION, "sync_parent", "dominationStrategy", "sync");
        registry.setParent(GameModeRegistry.DOMINATION, "child", "sync_parent");
        assertEquals(PointActivationStrategy.SYNC, registry.rules(GameModeRegistry.DOMINATION, "child",
                data.rules(GameModeRegistry.DOMINATION)).dominationStrategy());

        registry.setString(GameModeRegistry.BREAKTHROUGH, "arena", "breakthroughVariant", "captain");
        registry.setInt(GameModeRegistry.BREAKTHROUGH, "arena", "breakthroughLegs", 1);
        registry.setInt(GameModeRegistry.BREAKTHROUGH, "arena", "attackerTickets", -1);
        registry.setBoolean(GameModeRegistry.BREAKTHROUGH, "arena", "showUnlimitedTickets", true);
        registry.setString(GameModeRegistry.BREAKTHROUGH, "arena", "breakthroughAttacker", "yellow");
        assertEquals(BreakthroughVariant.CAPTAIN, registry.rules(GameModeRegistry.BREAKTHROUGH, "arena",
                data.rules(GameModeRegistry.BREAKTHROUGH)).breakthroughVariant());
        assertEquals(1, registry.rules(GameModeRegistry.BREAKTHROUGH, "arena",
                data.rules(GameModeRegistry.BREAKTHROUGH)).breakthroughLegs());
        assertEquals(TeamSide.YELLOW, registry.rules(GameModeRegistry.BREAKTHROUGH, "arena",
                data.rules(GameModeRegistry.BREAKTHROUGH)).breakthroughAttacker());
        assertEquals(-1, registry.rules(GameModeRegistry.BREAKTHROUGH, "arena",
                data.rules(GameModeRegistry.BREAKTHROUGH)).attackerTickets());
        assertTrue(registry.rules(GameModeRegistry.BREAKTHROUGH, "arena",
                data.rules(GameModeRegistry.BREAKTHROUGH)).showUnlimitedTickets());
        for (String modeId : java.util.List.of(GameModeRegistry.DOMINATION,
                GameModeRegistry.BREAKTHROUGH, GameModeRegistry.CAPTURE_THE_FLAG)) {
            registry.setInt(modeId, "rules", "squadMaxMembers", 4);
            registry.setInt(modeId, "rules", "respawnBeaconHealth", 100);
            registry.setInt(modeId, "rules", "captainVoteSeconds", 12);
            registry.setInt(modeId, "rules", "captainReplacementVoteSeconds", 7);
            assertEquals(4, registry.rules(modeId, "rules", data.rules(modeId)).squadMaxMembers());
            assertEquals(100, registry.rules(modeId, "rules", data.rules(modeId)).respawnBeaconHealth());
            assertEquals(12, registry.rules(modeId, "rules", data.rules(modeId)).captainVoteSeconds());
            assertEquals(7, registry.rules(modeId, "rules", data.rules(modeId)).captainReplacementVoteSeconds());
        }

        registry.setString(GameModeRegistry.CAPTURE_THE_FLAG, "arena", "ctfCarrierRestriction", "no_weapons");
        assertEquals(CarrierRestriction.NO_WEAPONS, registry.rules(GameModeRegistry.CAPTURE_THE_FLAG, "arena",
                data.rules(GameModeRegistry.CAPTURE_THE_FLAG)).ctfCarrierRestriction());
        assertThrows(IllegalArgumentException.class, () -> registry.setString(
                GameModeRegistry.TEAM_DEATHMATCH, "arena", "ctfVariant", "classic"));
    }
    @Test
    void dominationBossBarDisplayIsAMapRule() {
        SFGameSavedData data = new SFGameSavedData();
        RuleConfigRegistry registry = new RuleConfigRegistry(directory);
        assertTrue(registry.reload(data).isEmpty());
        MatchRules fallback = data.rules(GameModeRegistry.DOMINATION);

        assertEquals(DominationBossBar.TIME, registry.rules(
                GameModeRegistry.DOMINATION, "default", fallback).dominationBossBar());
        registry.setString(GameModeRegistry.DOMINATION, "default", "dominationBossBar", "SCORE");
        assertEquals(DominationBossBar.SCORE, registry.rules(
                GameModeRegistry.DOMINATION, "default", fallback).dominationBossBar());
        assertThrows(IllegalArgumentException.class, () -> registry.setString(
                GameModeRegistry.TEAM_DEATHMATCH, "default", "dominationBossBar", "score"));
    }

    @Test
    void economyRulesAreModeScopedAndJsonBacked() {
        SFGameSavedData data = new SFGameSavedData();
        RuleConfigRegistry registry = new RuleConfigRegistry(directory);
        assertTrue(registry.reload(data).isEmpty());

        registry.setInt(GameModeRegistry.BREAKTHROUGH, "arena", "killCurrency", 41);
        registry.setInt(GameModeRegistry.DOMINATION, "arena", "killCurrency", 42);
        registry.setInt(GameModeRegistry.CAPTURE_THE_FLAG, "arena", "killCurrency", 43);
        registry.setInt(GameModeRegistry.CAPTURE_THE_FLAG, "arena", "ctfHomeFlagCaptureCurrency", 77);
        registry.setBoolean(GameModeRegistry.BREAKTHROUGH, "arena", "economyEnabled", false);
        registry.setBoolean(GameModeRegistry.DOMINATION, "arena", "economyEnabled", false);
        registry.setBoolean(GameModeRegistry.CAPTURE_THE_FLAG, "arena", "economyEnabled", false);

        assertEquals(41, registry.rules(GameModeRegistry.BREAKTHROUGH, "arena",
                data.rules(GameModeRegistry.BREAKTHROUGH)).killCurrency());
        assertEquals(42, registry.rules(GameModeRegistry.DOMINATION, "arena",
                data.rules(GameModeRegistry.DOMINATION)).killCurrency());
        assertEquals(43, registry.rules(GameModeRegistry.CAPTURE_THE_FLAG, "arena",
                data.rules(GameModeRegistry.CAPTURE_THE_FLAG)).killCurrency());
        assertEquals(77, registry.rules(GameModeRegistry.CAPTURE_THE_FLAG, "arena",
                data.rules(GameModeRegistry.CAPTURE_THE_FLAG)).ctfHomeFlagCaptureCurrency());
        assertFalse(registry.rules(GameModeRegistry.BREAKTHROUGH, "arena",
                data.rules(GameModeRegistry.BREAKTHROUGH)).economyEnabled());
        assertFalse(registry.rules(GameModeRegistry.DOMINATION, "arena",
                data.rules(GameModeRegistry.DOMINATION)).economyEnabled());
        assertFalse(registry.rules(GameModeRegistry.CAPTURE_THE_FLAG, "arena",
                data.rules(GameModeRegistry.CAPTURE_THE_FLAG)).economyEnabled());
        assertThrows(IllegalArgumentException.class, () -> registry.setInt(
                GameModeRegistry.TEAM_DEATHMATCH, "arena", "killCurrency", 1));
        assertThrows(IllegalArgumentException.class, () -> registry.setInt(
                GameModeRegistry.DOMINATION, "arena", "ctfHomeFlagCaptureCurrency", 1));
    }

    @Test
    void modeScopedRulesFollowTheAdminCatalogInTheMapLayout() {
        SFGameSavedData data = new SFGameSavedData();
        RuleConfigRegistry registry = new RuleConfigRegistry();
        registry.useConfigRoot(directory);
        assertTrue(registry.reload(data).isEmpty(), () -> registry.errors().toString());

        // Breakthrough owns its sector timer; a stale CTF gate used to reject it.
        registry.setInt(GameModeRegistry.BREAKTHROUGH, "default", "sectorTransitionSeconds", 7);
        assertEquals(7, registry.rules(GameModeRegistry.BREAKTHROUGH, "default",
                data.rules(GameModeRegistry.BREAKTHROUGH)).sectorTransitionSeconds());
        // The CTF runtime reads captureTimeSeconds for territory captures.
        registry.setInt(GameModeRegistry.CAPTURE_THE_FLAG, "default", "captureTimeSeconds", 23);
        assertEquals(23, registry.rules(GameModeRegistry.CAPTURE_THE_FLAG, "default",
                data.rules(GameModeRegistry.CAPTURE_THE_FLAG)).captureTimeSeconds());
        assertThrows(IllegalArgumentException.class, () -> registry.setInt(
                GameModeRegistry.CAPTURE_THE_FLAG, "default", "breakthroughLegs", 1));
    }

}
