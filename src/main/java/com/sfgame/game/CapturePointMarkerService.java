package com.sfgame.game;

import com.sfgame.data.CapturePointDefinition;
import com.sfgame.data.CaptureRegion;
import com.sfgame.entity.CapturePointMarkerEntity;
import com.sfgame.registry.ModEntities;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Renders the currently active Domination/Breakthrough objectives in-world.
 *
 * <p>A single uniformly-scaled TextDisplay renders both the label and its
 * background. Keeping both layers on one entity prevents depth ordering issues,
 * while the uniform scale preserves the normal Minecraft font proportions.</p>
 */
final class CapturePointMarkerService {
    private static final float LABEL_SCALE = 4.0F;
    private static final String MARKER_TAG = "sfgame_capture_point_marker";
    private static final int BLINK_INTERVAL_TICKS = 8;
    private static final int MARKER_TEXT_VISIBLE = 0xFF;
    private static final int MARKER_TEXT_BLINK_OFF = 0x30;
    private static final int MARKER_BACKGROUND_VISIBLE = 0xD0;
    private static final int MARKER_BACKGROUND_BLINK_OFF = 0x30;

    private final Map<String, MarkerEntry> markers = new HashMap<>();
    private boolean staleEntitiesCleared;

    void refresh(MinecraftServer server, List<CapturePointDefinition> active,
                 Map<String, CapturePointState> states) {
        if (!staleEntitiesCleared) {
            discardTaggedEntities(server);
            staleEntitiesCleared = true;
        }
        Set<String> ids = new HashSet<>();
        for (CapturePointDefinition point : active) ids.add(point.id());
        markers.entrySet().removeIf(entry -> {
            if (ids.contains(entry.getKey()) && entry.getValue().isAlive()) return false;
            entry.getValue().discard();
            return true;
        });

        boolean blinkOn = (server.getTickCount() / BLINK_INTERVAL_TICKS) % 2 == 0;
        for (CapturePointDefinition point : active) {
            CaptureRegion region = point.region();
            String signature = regionSignature(region);
            MarkerVisual visual = MarkerVisual.from(states.get(point.id()), blinkOn);
            MarkerEntry existing = markers.get(point.id());
            if (existing != null && !existing.signature().equals(signature)) {
                existing.discard();
                markers.remove(point.id());
                existing = null;
            }
            if (existing != null) {
                if (!existing.visual().equals(visual)) {
                    configureMarker(existing.entity(), point.id(), visual);
                    markers.put(point.id(), new MarkerEntry(existing.entity(), signature, visual));
                }
                continue;
            }

            ResourceLocation dimension = ResourceLocation.tryParse(region.dimension());
            ServerLevel level = dimension == null ? null
                    : server.getLevel(ResourceKey.create(Registries.DIMENSION, dimension));
            if (level == null) continue;
            int surface = region.minY() == null
                    ? SpawnRegionResolver.surface(level,
                    (int) Math.floor(region.centerX()), (int) Math.floor(region.centerZ()))
                    : region.minY();
            double y = surface + 3.0;
            if (region.maxY() != null) y = Math.min(y, region.maxY() + 1.5);

            CapturePointMarkerEntity marker = ModEntities.CAPTURE_POINT_MARKER.get().create(level);
            if (marker == null) continue;
            prepare(marker, region.centerX(), y, region.centerZ());
            configureMarker(marker, point.id(), visual);
            if (level.addFreshEntity(marker)) {
                markers.put(point.id(), new MarkerEntry(marker, signature, visual));
            } else marker.discard();
        }
    }

    void clear() {
        markers.values().forEach(MarkerEntry::discard);
        markers.clear();
    }

    private static void prepare(CapturePointMarkerEntity marker, double x, double y, double z) {
        marker.moveTo(x, y, z, 0.0F, 0.0F);
        marker.setNoGravity(true);
        marker.setInvulnerable(true);
        marker.setSilent(true);
        marker.addTag(MARKER_TAG);
    }

    private static void configureMarker(CapturePointMarkerEntity marker, String pointId, MarkerVisual visual) {
        CompoundTag tag = new CompoundTag();
        marker.saveWithoutId(tag);
        Component text = Component.literal(pointId).withStyle(visual.side().color());
        tag.putString("text", Component.Serializer.toJson(text));
        tag.putInt("line_width", 1000);
        tag.putInt("background", visual.backgroundColor());
        tag.putByte("text_opacity", (byte) visual.textOpacity());
        // Text shadow offset is scaled together with the marker. At oblique
        // viewing angles that enlarged offset looks like a second, malformed
        // glyph, so capture-point labels deliberately render without it.
        tag.putBoolean("shadow", false);
        tag.putBoolean("see_through", true);
        tag.putBoolean("default_background", false);
        tag.putString("alignment", "center");
        tag.putString("billboard", "center");
        tag.putFloat("view_range", 4.0F);
        tag.putFloat("width", 1.0F);
        tag.putFloat("height", 1.0F);
        putFullBrightness(tag);

        CompoundTag transformation = new CompoundTag();
        transformation.put("translation", floats(0.0F, 0.0F, 0.0F));
        transformation.put("scale", floats(LABEL_SCALE, LABEL_SCALE, 1.0F));
        transformation.put("left_rotation", floats(0.0F, 0.0F, 0.0F, 1.0F));
        transformation.put("right_rotation", floats(0.0F, 0.0F, 0.0F, 1.0F));
        tag.put("transformation", transformation);
        marker.load(tag);
    }

    private static void discardTaggedEntities(MinecraftServer server) {
        List<Entity> stale = new ArrayList<>();
        for (ServerLevel level : server.getAllLevels()) {
            for (Entity entity : level.getAllEntities()) {
                if (entity.getTags().contains(MARKER_TAG)) stale.add(entity);
            }
        }
        stale.forEach(Entity::discard);
    }

    private static void putFullBrightness(CompoundTag tag) {
        CompoundTag brightness = new CompoundTag();
        brightness.putInt("block", 15);
        brightness.putInt("sky", 15);
        tag.put("brightness", brightness);
    }

    private static ListTag floats(float... values) {
        ListTag result = new ListTag();
        for (float value : values) result.add(FloatTag.valueOf(value));
        return result;
    }

    private static String regionSignature(CaptureRegion region) {
        return region.dimension() + '|' + region.centerX() + '|' + region.centerZ()
                + '|' + region.minY() + '|' + region.maxY();
    }

    private record MarkerEntry(CapturePointMarkerEntity entity, String signature, MarkerVisual visual) {
        private boolean isAlive() {
            return entity.isAlive();
        }

        private void discard() {
            entity.discard();
        }
    }

    record MarkerVisual(TeamSide side, boolean contested, boolean lit) {
        static MarkerVisual from(CapturePointState state, boolean blinkOn) {
            if (state == null) return new MarkerVisual(TeamSide.NONE, false, true);
            TeamSide side = state.owner() != TeamSide.NONE ? state.owner() : state.contender();
            boolean underAttack = state.contested()
                    || state.contender() != TeamSide.NONE && state.contender() != state.owner()
                    && state.progress() > 0.0 && state.progress() < 1.0;
            return new MarkerVisual(side, underAttack, !underAttack || blinkOn);
        }

        int textOpacity() {
            return lit ? MARKER_TEXT_VISIBLE : MARKER_TEXT_BLINK_OFF;
        }

        int backgroundColor() {
            int rgb = side == TeamSide.NONE ? 0x555555 : side.color().getColor() & 0xFFFFFF;
            int red = (rgb >>> 16 & 0xFF) * 38 / 100;
            int green = (rgb >>> 8 & 0xFF) * 38 / 100;
            int blue = (rgb & 0xFF) * 38 / 100;
            int alpha = lit ? MARKER_BACKGROUND_VISIBLE : MARKER_BACKGROUND_BLINK_OFF;
            return alpha << 24 | red << 16 | green << 8 | blue;
        }
    }
}
