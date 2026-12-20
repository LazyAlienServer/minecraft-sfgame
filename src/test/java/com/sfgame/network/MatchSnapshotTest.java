package com.sfgame.network;

import io.netty.buffer.Unpooled;
import com.sfgame.data.ArenaPosition;
import com.sfgame.game.MatchPhase;
import com.sfgame.game.GameModeRegistry;
import com.sfgame.game.TeamSide;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.jupiter.api.Test;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MatchSnapshotTest {
    @Test
    void classViewPreservesIconRenderingConfiguration() {
        MatchSnapshot.ClassView expected = new MatchSnapshot.ClassView(
                "assault", "Assault", "Frontline", "tacz:modern_kinetic_gun", "png",
                "example:textures/gui/classes/hk416d.png", "tacz:hk416d", 20.0, 1.05, 90);
        FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            expected.encode(buffer);

            assertEquals(expected, MatchSnapshot.ClassView.decode(buffer));
        } finally {
            buffer.release();
        }
    }
    @Test
    void roundTripsDevRegionMetadataAndOrdinalFlag() {
        MatchSnapshot.DevRegion region = new MatchSnapshot.DevRegion(1, 2, 3, 4, 5, 6, 0x30112233,
                "point_respawn_inside_region", TeamSide.RED, "Sector1", "PointA", "inside", 2, 3,
                "breakthrough:Sector1:PointA:red:inside:2", "minecraft:overworld");
        FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            region.encode(buffer);
            MatchSnapshot.DevRegion decoded = MatchSnapshot.DevRegion.decode(buffer);
            assertEquals(region, decoded);
            assertEquals("point_respawn_inside_region", decoded.kind());
            assertEquals(TeamSide.RED, decoded.team());
            assertEquals("Sector1", decoded.sectorId());
            assertEquals("PointA", decoded.pointId());
            assertEquals("inside", decoded.slot());
            assertEquals(2, decoded.index());
            assertEquals(3, decoded.count());
            assertEquals("minecraft:overworld", decoded.dimension());
            assertTrue(decoded.hasOrdinal());
            assertEquals(0x30112233, decoded.color());
        } finally {
            buffer.release();
        }
        assertTrue(new MatchSnapshot.DevRegion(1, 2, 3, 4, 5, 6, 0x30112233,
                "team_spawn_dot", TeamSide.BLUE, "", "", "", 1, 1, "team:blue:1",
                "minecraft:overworld").hasOrdinal() == false);
    }

    @Test
    void roundTripsGenericEconomyAndShopFields() {
        MatchSnapshot expected = new MatchSnapshot(
                GameModeRegistry.DOMINATION, "Default", MatchPhase.RUNNING, TeamSide.RED,
                1, 2, 3, 4, 100, 321, true, 1, 2, 3, 4,
                "assault", "medic", true, false, List.of(),
                "", TeamSide.NONE, TeamSide.NONE, 0, true, 0, 0, 0, 0, "",
                null, null, 0, false, null, null, List.of(), List.of(new MatchSnapshot.CaptainCandidate("old", "Old")),
                "new", "New", 5, true, List.of(new MatchSnapshot.CaptainCandidate("anchor", "Anchor")),
                false, List.of(new MatchSnapshot.RespawnOption("squad:anchor", "squad", "Anchor",
                        "00000000-0000-0000-0000-000000000001",
                        "sfgame:textures/gui/respawn/points/breakthrough/arena/sector/a.png")),
                null, null, true, 73, true, List.of(),
                List.of(new MatchSnapshot.ShopView("medkit", "医疗包", "minecraft:golden_apple", 50)),
                List.of(new MatchSnapshot.SupplyView(
                        "elite_drop", "elite_class", "精英突击", "minecraft:iron_sword", 2)),
                List.of(new MatchSnapshot.DevRegion(1, 2, 3, 4, 5, 6, 0x30FF0000)),
                new ArenaPosition("minecraft:overworld", 10, 64, -20, 0, 0),
                new ArenaPosition("minecraft:overworld", 14, 70, -15, 0, 0));
        FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            expected.encode(buffer);
            MatchSnapshot actual = MatchSnapshot.decode(buffer);
            assertEquals(expected, actual);
            assertEquals("Default", actual.mapName());
            assertTrue(actual.economyEnabled());
            assertTrue(actual.showUnlimitedTime());
            assertTrue(actual.showUnlimitedTickets());
            assertTrue(actual.devMode());
            assertEquals(73, actual.currency());
            assertEquals("sfgame:textures/gui/respawn/points/breakthrough/arena/sector/a.png",
                    actual.respawnOptions().get(0).previewTexture());
            assertEquals("medkit", actual.shopItems().get(0).id());
            assertEquals(2, actual.supplyItems().get(0).quantity());
            assertEquals(1, actual.devRegions().size());
            assertEquals(0x30FF0000, actual.devRegions().get(0).color());
            assertEquals(4.0, actual.devRegions().get(0).maxX());
            assertEquals(expected.selectionFirst(), actual.selectionFirst());
            assertEquals(expected.selectionSecond(), actual.selectionSecond());
        } finally {
            buffer.release();
        }
    }

}
