package com.sfgame.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.ParseResults;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import com.mojang.brigadier.tree.ArgumentCommandNode;
import com.sfgame.data.ArenaPosition;
import com.sfgame.data.BoxCaptureRegion;
import com.sfgame.game.GameModeRegistry;
import com.sfgame.game.StartIssue;
import com.sfgame.game.TeamSide;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
final class SFGameCommandsTest {
    @Test
    void selectedBoxIncludesBothTargetedBlocksAtNegativeCoordinates() {
        ArenaPosition first = new ArenaPosition("minecraft:overworld", -25, 73, -71, 0, 0);
        ArenaPosition second = new ArenaPosition("minecraft:overworld", -19, 75, -72, 0, 0);

        BoxCaptureRegion region = SFGameCommands.selectedBlockBox(first, second, null, null);

        assertEquals(-25.0, region.minX());
        assertEquals(-19, Math.floor(region.maxX()));
        assertEquals(-72.0, region.minZ());
        assertEquals(-71, Math.floor(region.maxZ()));
    }

    @Test
    void pointAddBoxDefaultsToCornerHeightAndFullOnlyWhenRequested() {
        ArenaPosition first = new ArenaPosition("minecraft:overworld", -25, 73, -71, 0, 0);
        ArenaPosition second = new ArenaPosition("minecraft:overworld", -19, 75, -72, 0, 0);

        BoxCaptureRegion bounded = SFGameCommands.selectedPointBox(first, second, false);
        assertEquals(73, bounded.minY());
        assertEquals(75, bounded.maxY());

        BoxCaptureRegion full = SFGameCommands.selectedPointBox(first, second, true);
        assertNull(full.minY());
        assertNull(full.maxY());
    }

    @Test
    void pointAndSectorCommandsSupportOptionalIdsAndFull() {
        CommandDispatcher<CommandSourceStack> point = new CommandDispatcher<>();
        point.register(SFGameCommands.pointCommands());
        assertParses(point, "point add box");
        assertParses(point, "point add box full");
        assertParses(point, "point add box alpha");
        assertParses(point, "point add box alpha full");
        assertParses(point, "point add box full alpha");
        assertParses(point, "point add square 8");
        assertParses(point, "point add square alpha 8");
        assertParses(point, "point set box alpha");
        assertParses(point, "point remove alpha");

        CommandDispatcher<CommandSourceStack> sector = new CommandDispatcher<>();
        sector.register(SFGameCommands.sectorCommands());
        assertParses(sector, "sector add");
        assertParses(sector, "sector add first");
        assertParses(sector, "sector set order first 2");
        assertParses(sector, "sector status first");
        assertParses(sector, "sector remove first");
        assertParses(sector, "sector point add box first");
        assertParses(sector, "sector point add box first full");
        assertParses(sector, "sector point add box first a");
        assertParses(sector, "sector point add box first a full");
        assertParses(sector, "sector point add box first full a");
        assertParses(sector, "sector point add square first 8");
        assertParses(sector, "sector point add square first a 8");
        assertParses(sector, "sector point set box first a");
        assertParses(sector, "sector point set radius first a 9");
        assertParses(sector, "sector point set height first a full");
        assertParses(sector, "sector point set height first a 60 80");
        assertParses(sector, "sector point remove first a");
        assertNull(sector.getRoot().getChild("sector").getChild("spawn"));

        CommandDispatcher<CommandSourceStack> spawn = new CommandDispatcher<>();
        spawn.register(SFGameCommands.spawnCommands());
        assertParses(spawn, "spawn team red add dot");
        assertParses(spawn, "spawn team red add box");
        assertParses(spawn, "spawn team red add box full");
        assertParses(spawn, "spawn team red add square 8");
        assertParses(spawn, "spawn team red list");
        assertParses(spawn, "spawn team red remove 1");
        assertParses(spawn, "spawn team red clear");
        assertParses(spawn, "spawn sector first attacker add dot");
        assertParses(spawn, "spawn sector first attacker add box full");
        assertParses(spawn, "spawn sector first defender add square 8");
        assertParses(spawn, "spawn sector first attacker list");
        assertParses(spawn, "spawn sector first defender remove 1");
        assertParses(spawn, "spawn sector first attacker clear");
        assertParses(spawn, "spawn point first a red inside add dot");
        assertParses(spawn, "spawn point first a blue inside add box full");
        assertParses(spawn, "spawn point first a red nearby add square 8");
        assertParses(spawn, "spawn point first a blue nearby list");
        assertParses(spawn, "spawn point first a red inside remove 1");
        assertParses(spawn, "spawn point first a blue nearby clear");
    }

    @Test
    void startIssueSuggestionUsesClickToFillChatCommand() {
        StartIssue issue = StartIssue.suggestion("Sector first needs an attacker spawn",
                "/sfgame spawn sector first attacker add dot");
        Component message = SFGameCommands.startIssueComponent(issue, true);

        Component quick = message.getSiblings().stream()
                .filter(sibling -> sibling.getString().contains("[快速生成]"))
                .findFirst().orElseThrow();
        ClickEvent click = quick.getStyle().getClickEvent();
        assertNotNull(click);
        assertEquals(ClickEvent.Action.SUGGEST_COMMAND, click.getAction());
        assertEquals(issue.suggestedCommand(), click.getValue());
    }

    @Test
    void autoIdsUseNextUnusedAlphabeticName() {
        assertEquals("A", SFGameCommands.nextAlphabeticId(java.util.stream.Stream.empty()));
        assertEquals("B", SFGameCommands.nextAlphabeticId(java.util.stream.Stream.of("A", "custom")));
        assertEquals("A", SFGameCommands.nextAlphabeticId(java.util.stream.Stream.of("a")));
        assertEquals("C", SFGameCommands.nextAlphabeticId(java.util.stream.Stream.of("B", "A", "1")));
        assertEquals("AA", SFGameCommands.nextAlphabeticId(
                java.util.stream.IntStream.rangeClosed('A', 'Z').mapToObj(value -> String.valueOf((char) value))));
    }

    @Test
    void addBoxFullFlagIsNotSuggestedAndDoesNotReplacePointNameParsing() {
        var pointAddBox = SFGameCommands.pointCommands().build()
                .getChild("add").getChild("box");
        var sectorAddBox = SFGameCommands.sectorCommands().build()
                .getChild("point").getChild("add").getChild("box").getChild("sector");

        assertNotNull(pointAddBox);
        assertNotNull(sectorAddBox);
        assertTrue(pointAddBox.getChild("full") instanceof ArgumentCommandNode);
        assertTrue(sectorAddBox.getChild("full") instanceof ArgumentCommandNode);
        assertTrue(SFGameCommands.FULL_FLAG_ARGUMENT.listSuggestions(null, new SuggestionsBuilder("", 0))
                .join().isEmpty());
    }

    @Test
    void buildStatusFormatsBothSetboxCorners() {
        BoxCaptureRegion bounded = new BoxCaptureRegion("minecraft:overworld",
                -25, Math.nextDown(-18.0), -72, Math.nextDown(-70.0), 60, 75);
        assertEquals("minecraft:overworld -25 60 -72", SFGameCommands.buildCornerText(bounded, true));
        assertEquals("minecraft:overworld -19 75 -71", SFGameCommands.buildCornerText(bounded, false));

        BoxCaptureRegion fullHeight = (BoxCaptureRegion) bounded.withHeight(null, null);
        assertEquals("minecraft:overworld -25 full-height -72",
                SFGameCommands.buildCornerText(fullHeight, true));
        assertEquals("minecraft:overworld -19 full-height -71",
                SFGameCommands.buildCornerText(fullHeight, false));
    }

    @Test
    void scoreCommandParsesTimeAndTeamUpdates() {
        CommandDispatcher<CommandSourceStack> dispatcher = new CommandDispatcher<>();
        dispatcher.register(SFGameCommands.scoreCommands());

        assertParses(dispatcher, "score");
        assertParses(dispatcher, "score time 300");
        assertParses(dispatcher, "score currency Dev 500");
        assertParses(dispatcher, "score tickets 75");
        assertParses(dispatcher, "score tickets -1");
        assertParses(dispatcher, "score leg 10");
        assertParses(dispatcher, "score sector 3");
        assertParses(dispatcher, "score red 12");
        assertParses(dispatcher, "score green 1000000");

        ParseResults<CommandSourceStack> negativeTime = dispatcher.parse("score time -1", null);
        assertTrue(negativeTime.getExceptions().isEmpty());
    }

    @Test
    void supplyCommandParsesEveryAdministrationVariant() {
        CommandDispatcher<CommandSourceStack> dispatcher = new CommandDispatcher<>();
        dispatcher.register(SFGameCommands.supplyCommands());

        assertParses(dispatcher, "supply list");
        assertParses(dispatcher, "supply list red");
        assertNull(dispatcher.getRoot().getChild("supply").getChild("push").getChild("preset"));
        ParseResults<CommandSourceStack> removedPreset = dispatcher.parse(
                "supply push preset red field_apples", null);
        assertTrue(!removedPreset.getExceptions().isEmpty() || removedPreset.getReader().canRead());
        assertParses(dispatcher, "supply push item red 2 2 minecraft:golden_apple");
        assertParses(dispatcher, "supply push elite red elite_assault 1");
        ParseResults<CommandSourceStack> oldItem = dispatcher.parse(
                "supply push item red emergency_apples 2 2 minecraft:golden_apple", null);
        assertTrue(!oldItem.getExceptions().isEmpty() || oldItem.getReader().canRead());
        assertParses(dispatcher, "supply remove red emergency_apples");
        assertParses(dispatcher, "supply clear red");
    }
    @Test
    void vehicleAddDoesNotAcceptPlayerSuppliedId() {
        CommandDispatcher<CommandSourceStack> dispatcher = new CommandDispatcher<>();
        dispatcher.register(SFGameCommands.breakthroughVehicleCommands());
        assertParses(dispatcher, "vehicle add minecraft:minecart attacker");
        assertParses(dispatcher, "vehicle add minecraft:minecart defender 300");
        ParseResults<CommandSourceStack> oldVehicle = dispatcher.parse(
                "vehicle add slot_1 minecraft:minecart attacker", null);
        assertTrue(!oldVehicle.getExceptions().isEmpty() || oldVehicle.getReader().canRead());
        assertNull(dispatcher.getRoot().getChild("vehicle").getChild("add").getChild("id"));
    }

    @Test
    void vehicleSetSelectsSlotBeforeParametersAndSuggestsAllParameters() {
        CommandDispatcher<CommandSourceStack> dispatcher = new CommandDispatcher<>();
        dispatcher.register(SFGameCommands.breakthroughVehicleCommands());
        String id = "4a2ed56a-2a80-4296-917a-d0304c2bb523";
        assertParses(dispatcher, "vehicle set " + id);
        assertParses(dispatcher, "vehicle set " + id + " entity minecraft:minecart");
        assertParses(dispatcher, "vehicle set " + id + " role attacker");
        assertParses(dispatcher, "vehicle set " + id + " interval 300");
        assertParses(dispatcher, "vehicle set " + id + " health 250");
        assertParses(dispatcher, "vehicle set " + id + " health default");
        assertParses(dispatcher, "vehicle set " + id + " offset 1.5");
        assertParses(dispatcher, "vehicle set " + id + " energy 75");
        assertParses(dispatcher, "vehicle set " + id + " ammo minecraft:firework_rocket 32");
        assertParses(dispatcher, "vehicle set " + id + " ammo none");

        ParseResults<CommandSourceStack> oldOrder = dispatcher.parse(
                "vehicle set entity " + id + " minecraft:minecart", null);
        assertTrue(!oldOrder.getExceptions().isEmpty() || oldOrder.getReader().canRead());

        Suggestions suggestions = dispatcher.getCompletionSuggestions(
                dispatcher.parse("vehicle set " + id + " ", null)).join();
        java.util.Set<String> parameters = suggestions.getList().stream()
                .map(suggestion -> suggestion.getText())
                .collect(java.util.stream.Collectors.toSet());
        assertEquals(7, parameters.size(), suggestions.getList().toString());
        assertEquals(java.util.Set.of("ammo", "energy", "entity", "health", "interval", "offset", "role"),
                parameters);
    }

    @Test
    void spawnCommandsParseRegionAdministration() {
        CommandDispatcher<CommandSourceStack> dispatcher = new CommandDispatcher<>();
        dispatcher.register(SFGameCommands.spawnCommands());

        assertParses(dispatcher, "spawn set dot lobby");
        assertParses(dispatcher, "spawn set dot red");
        assertParses(dispatcher, "spawn set dot blue");
        assertParses(dispatcher, "spawn set dot yellow");
        assertParses(dispatcher, "spawn set dot green");
        assertParses(dispatcher, "spawn set region add red");
        assertParses(dispatcher, "spawn set region list blue");
        assertParses(dispatcher, "spawn set region remove yellow 2");
        assertParses(dispatcher, "spawn set region clear green");
        assertFalse(dispatcher.getRoot().getChild("spawn").getChild("region") != null);
        assertNull(dispatcher.getRoot().getChild("spawn").getChild("set").getChild("red"));
        assertNotNull(dispatcher.getRoot().getChild("spawn").getChild("team"));
        assertNotNull(dispatcher.getRoot().getChild("spawn").getChild("sector"));
        assertNotNull(dispatcher.getRoot().getChild("spawn").getChild("point"));
    }

    @Test
    void eliteSupplyTeamArgumentSuggestsEveryPlayableSide() {
        CommandDispatcher<CommandSourceStack> dispatcher = new CommandDispatcher<>();
        dispatcher.register(SFGameCommands.supplyCommands());

        Suggestions suggestions = dispatcher.getCompletionSuggestions(
                dispatcher.parse("supply push elite ", null)).join();
        assertTrue(suggestions.getList().stream().anyMatch(suggestion -> suggestion.getText().equals("red")));
        assertTrue(suggestions.getList().stream().anyMatch(suggestion -> suggestion.getText().equals("blue")));
        assertTrue(suggestions.getList().stream().anyMatch(suggestion -> suggestion.getText().equals("yellow")));
        assertTrue(suggestions.getList().stream().anyMatch(suggestion -> suggestion.getText().equals("green")));
    }

    @Test
    void teamJoinAndJoinNowAcceptMultiPlayerSelectors() {
        com.mojang.brigadier.tree.CommandNode<CommandSourceStack> team = SFGameCommands.teamCommands().build();
        assertNull(team.getChild("players"));
        assertNull(team.getChild("red"));
        com.mojang.brigadier.tree.CommandNode<CommandSourceStack> join = team.getChild("join");
        assertNotNull(join);
        com.mojang.brigadier.tree.CommandNode<CommandSourceStack> joinPlayers = join.getChild("players");
        assertNotNull(joinPlayers);
        for (String side : new String[]{"red", "blue", "yellow", "green", "random"}) {
            assertNotNull(joinPlayers.getChild(side), "Missing join team side: " + side);
        }
        for (String side : new String[]{"red", "blue", "yellow", "green", "random"}) {
            com.mojang.brigadier.tree.CommandNode<CommandSourceStack> sideNode = join.getChild(side);
            assertNotNull(sideNode, "Missing side-first join literal: " + side);
            assertNotNull(sideNode.getChild("players"));
        }
        assertNotNull(team.getChild("set").getChild("players"));
        assertNull(team.getChild("random"));
        assertNotNull(team.getChild("remove").getChild("players"));

        com.mojang.brigadier.tree.CommandNode<CommandSourceStack> joinNow = SFGameCommands.joinNowCommand().build();
        assertNotNull(joinNow.getChild("players"));
        assertNull(joinNow.getChild("player"));
    }

    @Test
    void breakthroughReportsRuntimeStateAndRejectsTeamScores() {
        assertFalse(SFGameCommands.supportsTeamScores(GameModeRegistry.BREAKTHROUGH));
        assertTrue(SFGameCommands.supportsTeamScores(GameModeRegistry.TEAM_DEATHMATCH));
        assertEquals("Remaining time=00:07:00, attacker=red, defender=blue, tickets=73, leg=2, sector=3/5",
                SFGameCommands.breakthroughScoreStatus(
                        420, TeamSide.RED, TeamSide.BLUE, 73, 2, 3, 5));
        assertTrue(SFGameCommands.scoreFieldVisible(GameModeRegistry.BREAKTHROUGH, "tickets"));
        assertFalse(SFGameCommands.scoreFieldVisible(GameModeRegistry.BREAKTHROUGH, "red"));
        assertFalse(SFGameCommands.scoreFieldVisible(GameModeRegistry.CAPTURE_THE_FLAG, "tickets"));
        assertTrue(SFGameCommands.scoreFieldVisible(GameModeRegistry.CAPTURE_THE_FLAG, "red"));
        assertTrue(SFGameCommands.scoreFieldVisible(GameModeRegistry.CAPTURE_THE_FLAG, "time"));
        assertTrue(SFGameCommands.scoreFieldVisible(GameModeRegistry.CAPTURE_THE_FLAG, "currency"));
        assertTrue(SFGameCommands.scoreFieldVisible(GameModeRegistry.BREAKTHROUGH, "currency"));
        assertTrue(SFGameCommands.scoreFieldVisible(GameModeRegistry.DOMINATION, "currency"));
        assertFalse(SFGameCommands.scoreFieldVisible(GameModeRegistry.TEAM_DEATHMATCH, "currency"));
    }

    private static void assertParses(CommandDispatcher<CommandSourceStack> dispatcher, String command) {
        ParseResults<CommandSourceStack> result = dispatcher.parse(command, null);
        assertTrue(result.getExceptions().isEmpty(), result.getExceptions().toString());
        assertFalse(result.getReader().canRead(), "Unparsed input: " + result.getReader().getRemaining());
    }
}
