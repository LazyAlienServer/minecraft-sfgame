package com.sfgame.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.sfgame.SFGame;
import com.sfgame.entity.CapturePointMarkerEntity;
import com.sfgame.entity.DeployableBeaconEntity;
import com.sfgame.game.TeamSide;
import com.sfgame.registry.ModEntities;
import com.tacz.guns.api.client.gameplay.IClientPlayerGunOperator;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import java.util.ArrayList;
import java.util.List;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

public final class ClientEvents {
    private static final KeyMapping OPEN_MENU = new KeyMapping("key.sfgame.open_menu",
            InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_M, "key.categories.sfgame");
    private static final KeyMapping OPEN_SQUAD = new KeyMapping("key.sfgame.open_squad",
            InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_N, "key.categories.sfgame");

    @Mod.EventBusSubscriber(modid = SFGame.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static final class ModBus {
        @SubscribeEvent
        public static void registerKeys(RegisterKeyMappingsEvent event) {
            event.register(OPEN_MENU);
            event.register(OPEN_SQUAD);
        }
        @SubscribeEvent
        public static void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
            event.registerEntityRenderer(ModEntities.RESPAWN_BEACON.get(),
                    context -> (net.minecraft.client.renderer.entity.EntityRenderer) new DeployableBeaconRenderer(context));
            event.registerEntityRenderer(ModEntities.CAPTURE_POINT_MARKER.get(), CapturePointMarkerRenderer::new);
        }
    }

    @Mod.EventBusSubscriber(modid = SFGame.MOD_ID, value = Dist.CLIENT)
    public static final class ForgeBus {
        @SubscribeEvent(priority = EventPriority.HIGHEST)
        public static void stopSprintWhileAiming(TickEvent.ClientTickEvent event) {
            if (event.phase != TickEvent.Phase.END) return;
            LocalPlayer player = Minecraft.getInstance().player;
            if (player == null) return;
            if (player.isPassenger()) {
                net.minecraft.world.entity.Entity vehicle = player.getVehicle();
                if (vehicle != null && !vehicle.canSprint()) {
                    // Sprint is a vehicle control on some vehicles (e.g. Superb
                    // Warfare), not a player movement state. A lingering player
                    // sprint flag makes TACZ/Superb FOV alternate between sprint
                    // and walk modifiers every tick while driving.
                    if (player.isSprinting()) player.setSprinting(false);
                    return;
                }
            }
            if (!player.isSprinting()) return;
            if (player instanceof IClientPlayerGunOperator operator && operator.isAim()) {
                player.setSprinting(false);
            }
        }

        @SubscribeEvent
        public static void clientTick(TickEvent.ClientTickEvent event) {
            if (event.phase != TickEvent.Phase.END) return;
            while (OPEN_MENU.consumeClick()) {
                ClientMatchState.openScreen();
            }
            while (OPEN_SQUAD.consumeClick()) {
                ClientSquadState.openScreen();
            }
        }

        @SubscribeEvent
        public static void renderEntityHighlights(RenderLevelStageEvent event) {
            if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) return;
            Minecraft minecraft = Minecraft.getInstance();
            LocalPlayer player = minecraft.player;
            if (player == null || minecraft.level == null) return;
            List<WorldHighlightRenderer.Box> beaconBoxes = new ArrayList<>();
            List<WorldHighlightRenderer.Box> markerBoxes = new ArrayList<>();
            for (Entity entity : minecraft.level.entitiesForRendering()) {
                if (entity instanceof DeployableBeaconEntity beacon) {
                    TeamSide team = beacon.team();
                    if (team == TeamSide.NONE) continue;
                    Integer color = team.color().getColor();
                    int rgb = color == null ? 0xAAAAAA : color & 0xFFFFFF;
                    beaconBoxes.add(new WorldHighlightRenderer.Box(
                            beacon.getBoundingBox().inflate(0.08D), 0xFF000000 | rgb));
                } else if (entity instanceof CapturePointMarkerEntity marker) {
                    int color = WorldHighlightRenderer.markerColor(marker.textRenderState());
                    if (color == 0) continue;
                    markerBoxes.add(new WorldHighlightRenderer.Box(
                            WorldHighlightRenderer.markerBox(marker.getX(), marker.getY(), marker.getZ()), color));
                }
            }
            WorldHighlightRenderer.render(event.getPoseStack(), event.getCamera().getPosition(),
                    beaconBoxes, markerBoxes);
        }

        @SubscribeEvent
        public static void renderDevRegions(RenderLevelStageEvent event) {
            if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) return;
            com.sfgame.network.MatchSnapshot snapshot = ClientMatchState.snapshot();
            Minecraft minecraft = Minecraft.getInstance();
            LocalPlayer player = minecraft.player;
            if (snapshot == null || !snapshot.devMode() || player == null) {
                DevRegionRenderer.clearLabelTarget();
                return;
            }
            Vec3 camera = event.getCamera().getPosition();
            String currentDimension = player.level().dimension().location().toString();
            java.util.List<com.sfgame.network.MatchSnapshot.DevRegion> drawRegions =
                    new java.util.ArrayList<>(snapshot.devRegions());
            com.sfgame.data.ArenaPosition first = snapshot.selectionFirst();
            com.sfgame.data.ArenaPosition second = snapshot.selectionSecond();
            if (first != null && second != null
                    && first.dimension().equals(second.dimension())
                    && currentDimension.equals(first.dimension())) {
                double minX = Math.floor(Math.min(first.x(), second.x()));
                double maxX = Math.floor(Math.max(first.x(), second.x())) + 1.0D;
                double minY = Math.floor(Math.min(first.y(), second.y()));
                double maxY = Math.floor(Math.max(first.y(), second.y())) + 1.0D;
                double minZ = Math.floor(Math.min(first.z(), second.z()));
                double maxZ = Math.floor(Math.max(first.z(), second.z())) + 1.0D;
                drawRegions.add(new com.sfgame.network.MatchSnapshot.DevRegion(
                        minX, minY, minZ, maxX, maxY, maxZ, DevRegionRenderer.SELECTION_COLOR, "selection",
                        com.sfgame.game.TeamSide.NONE, "", "", "", 0, 0, "selection", currentDimension));
            }
            if (!drawRegions.isEmpty()) {
                Vec3 look = player.getViewVector(minecraft.getFrameTime());
                DevRegionRenderer.render(event.getPoseStack(), camera, drawRegions,
                        event.getProjectionMatrix(), look, currentDimension,
                        minecraft.getWindow().getGuiScaledWidth(), minecraft.getWindow().getGuiScaledHeight());
            } else {
                DevRegionRenderer.clearLabelTarget();
            }
        }

        @SubscribeEvent
        public static void renderScoreboard(RenderGuiOverlayEvent.Post event) {
            if (event.getOverlay() != VanillaGuiOverlay.HOTBAR.type()) return;
            SFGameScoreboardOverlay.render(event.getGuiGraphics(),
                    event.getWindow().getGuiScaledWidth(), event.getWindow().getGuiScaledHeight(),
                    ClientMatchState.snapshot());
            com.sfgame.network.MatchSnapshot snapshot = ClientMatchState.snapshot();
            if (snapshot != null && snapshot.devMode()) {
                Minecraft minecraft = Minecraft.getInstance();
                DevRegionRenderer.renderLabel(event.getGuiGraphics(), minecraft.options.renderDebug);
            }
        }

        @SubscribeEvent
        public static void loggedOut(ClientPlayerNetworkEvent.LoggingOut event) {
            ClientAdminState.clear();
            ClientSquadState.clear();
            ClientMatchState.clear();
        }
    }

    private ClientEvents() {}
}
