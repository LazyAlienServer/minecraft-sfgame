package com.sfgame.data;

import com.sfgame.game.TeamSide;
import net.minecraft.nbt.CompoundTag;

import javax.annotation.Nullable;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

public record CapturePointDefinition(String id, CaptureRegion region, int order,
                                     @Nullable ArenaPosition respawnPosition,
                                     @Nullable ArenaPosition nearbyRespawnPosition,
                                     Map<TeamSide, PointRespawnDefinition> teamRespawns) {
    public CapturePointDefinition(String id, CaptureRegion region, int order) {
        this(id, region, order, null, null, Map.of());
    }

    public CapturePointDefinition(String id, CaptureRegion region, int order,
                                  @Nullable ArenaPosition respawnPosition,
                                  @Nullable ArenaPosition nearbyRespawnPosition) {
        this(id, region, order, respawnPosition, nearbyRespawnPosition, Map.of());
    }

    public CapturePointDefinition {
        id = normalizeId(id);
        if (region == null) throw new IllegalArgumentException("Capture region is required");
        if (order < 1) throw new IllegalArgumentException("Point order must be positive");
        teamRespawns = teamRespawns == null ? Map.of() : Map.copyOf(teamRespawns);
    }

    public static String normalizeId(String id) {
        return SFGameId.normalizeCaseSensitive(id, "point");
    }

    public CapturePointDefinition withRegion(CaptureRegion value) {
        return new CapturePointDefinition(id, value, order, respawnPosition, nearbyRespawnPosition, teamRespawns);
    }
    public CapturePointDefinition withOrder(int value) {
        return new CapturePointDefinition(id, region, value, respawnPosition, nearbyRespawnPosition, teamRespawns);
    }
    public CapturePointDefinition withRespawnPosition(ArenaPosition value) {
        return new CapturePointDefinition(id, region, order, value, nearbyRespawnPosition, teamRespawns);
    }
    public CapturePointDefinition withNearbyRespawnPosition(ArenaPosition value) {
        return new CapturePointDefinition(id, region, order, respawnPosition, value, teamRespawns);
    }

    /** Team-specific respawn targets, falling back to legacy single-dot fields when unconverted. */
    public PointRespawnDefinition respawnsFor(TeamSide team) {
        PointRespawnDefinition configured = teamRespawns.get(team);
        if (configured != null) return configured;
        List<SpawnTarget> inside = respawnPosition == null
                ? List.of() : List.of(SpawnTarget.dot(respawnPosition));
        List<SpawnTarget> nearby = nearbyRespawnPosition == null
                ? List.of() : List.of(SpawnTarget.dot(nearbyRespawnPosition));
        return new PointRespawnDefinition(inside, nearby);
    }

    public CapturePointDefinition withTeamRespawns(TeamSide team, PointRespawnDefinition definition) {
        EnumMap<TeamSide, PointRespawnDefinition> copy = new EnumMap<>(TeamSide.class);
        copy.putAll(teamRespawns);
        copy.put(team, definition == null ? PointRespawnDefinition.empty() : definition);
        return new CapturePointDefinition(id, region, order, respawnPosition, nearbyRespawnPosition, copy);
    }

    public CapturePointDefinition withInsideTargets(TeamSide team, List<SpawnTarget> targets) {
        return withTeamRespawns(team, respawnsFor(team).withInside(targets));
    }

    public CapturePointDefinition withNearbyTargets(TeamSide team, List<SpawnTarget> targets) {
        return withTeamRespawns(team, respawnsFor(team).withNearby(targets));
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putString("Id", id); tag.putInt("Order", order); tag.put("Region", region.save());
        if (respawnPosition != null) tag.put("RespawnPosition", respawnPosition.save());
        if (nearbyRespawnPosition != null) tag.put("NearbyRespawnPosition", nearbyRespawnPosition.save());
        CompoundTag respawns = new CompoundTag();
        teamRespawns.forEach((team, definition) -> respawns.put(team.id(), definition.save()));
        if (!respawns.isEmpty()) tag.put("TeamRespawns", respawns);
        return tag;
    }

    public static CapturePointDefinition load(CompoundTag tag) {
        Map<TeamSide, PointRespawnDefinition> teamRespawns = new EnumMap<>(TeamSide.class);
        if (tag.contains("TeamRespawns")) {
            CompoundTag respawns = tag.getCompound("TeamRespawns");
            for (TeamSide side : TeamSide.PLAYABLE) {
                String key = null;
                for (String candidate : respawns.getAllKeys()) {
                    if (candidate.equalsIgnoreCase(side.id())) { key = candidate; break; }
                }
                if (key == null) continue;
                try {
                    teamRespawns.put(side, PointRespawnDefinition.load(respawns.getCompound(key)));
                } catch (IllegalArgumentException ignored) {
                    // Ignore malformed team respawn blocks and keep the point valid.
                }
            }
        }
        return new CapturePointDefinition(tag.getString("Id"), CaptureRegion.load(tag.getCompound("Region")),
                tag.getInt("Order"),
                tag.contains("RespawnPosition") ? ArenaPosition.load(tag.getCompound("RespawnPosition")) : null,
                tag.contains("NearbyRespawnPosition") ? ArenaPosition.load(tag.getCompound("NearbyRespawnPosition")) : null,
                teamRespawns);
    }
}
