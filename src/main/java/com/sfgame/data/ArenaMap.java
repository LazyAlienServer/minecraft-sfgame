package com.sfgame.data;

import com.sfgame.game.TeamSide;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

public final class ArenaMap {
    public static final int MAX_DISPLAY_NAME_LENGTH = 64;
    public static final int MAX_SPAWN_REGIONS = 16;
    private final String id;
    private String displayName;
    private ArenaPosition lobby;
    private final Map<TeamSide, List<SpawnTarget>> spawnTargets = new EnumMap<>(TeamSide.class);
    private DominationMapConfig domination = new DominationMapConfig();
    private BreakthroughMapConfig breakthrough = new BreakthroughMapConfig();
    private CaptureTheFlagMapConfig captureTheFlag = new CaptureTheFlagMapConfig();
    private MapBuildConfig build = new MapBuildConfig();
    private SupplyMapConfig supply = new SupplyMapConfig();

    public ArenaMap(String id) {
        this.id = SFGameId.normalize(id);
        this.displayName = this.id;
        TeamSide.PLAYABLE.forEach(side -> spawnTargets.put(side, new ArrayList<>()));
    }

    public String id() { return id; }
    public String displayName() { return displayName; }
    public void displayName(String value) {
        String normalized = value == null ? "" : value.trim();
        if (normalized.length() > MAX_DISPLAY_NAME_LENGTH) {
            throw new IllegalArgumentException("Map display name must be at most "
                    + MAX_DISPLAY_NAME_LENGTH + " characters");
        }
        displayName = normalized.isEmpty() ? id : normalized;
    }
    @Nullable public ArenaPosition lobby() { return lobby; }
    public void lobby(ArenaPosition value) { lobby = value; }
    public void clearLobby() { lobby = null; }

    /** Complete ordered spawn pool (dots and regions together). */
    public List<SpawnTarget> spawnTargets(TeamSide side) {
        return Collections.unmodifiableList(targetList(side));
    }

    /** Legacy view containing only dot entries. */
    public List<ArenaPosition> spawns(TeamSide side) {
        return targetList(side).stream().filter(SpawnTarget::isDot).map(SpawnTarget::dot).toList();
    }

    public void addSpawn(TeamSide side, ArenaPosition value) {
        addSpawnTarget(side, SpawnTarget.dot(value));
    }

    public boolean removeSpawn(TeamSide side, int index) {
        List<SpawnTarget> targets = targetList(side);
        int seen = 0;
        for (int i = 0; i < targets.size(); i++) {
            if (!targets.get(i).isDot()) continue;
            if (seen++ == index) {
                targets.remove(i);
                return true;
            }
        }
        return false;
    }

    public void clearSpawns(TeamSide side) {
        targetList(side).removeIf(SpawnTarget::isDot);
    }

    @Nullable public ArenaPosition randomSpawn(TeamSide side) {
        List<ArenaPosition> positions = spawns(side);
        return positions.isEmpty() ? null : positions.get(ThreadLocalRandom.current().nextInt(positions.size()));
    }

    /** Legacy box-only view; new regions may also be squares and are available via spawnTargets. */
    public List<BoxCaptureRegion> spawnRegions(TeamSide side) {
        return targetList(side).stream().filter(SpawnTarget::isRegion)
                .map(SpawnTarget::region).filter(BoxCaptureRegion.class::isInstance)
                .map(BoxCaptureRegion.class::cast).toList();
    }

    public void addSpawnTarget(TeamSide side, SpawnTarget target) {
        if (target == null) throw new IllegalArgumentException("Spawn target is required");
        List<SpawnTarget> targets = targetList(side);
        SpawnTarget.addBounded(targets, target);
    }

    public void addSpawnRegion(TeamSide side, CaptureRegion region) {
        addSpawnTarget(side, SpawnTarget.region(region));
    }

    public boolean removeSpawnTarget(TeamSide side, int index) {
        List<SpawnTarget> targets = targetList(side);
        if (index < 0 || index >= targets.size()) return false;
        targets.remove(index);
        return true;
    }

    public boolean removeSpawnRegion(TeamSide side, int index) {
        List<SpawnTarget> targets = targetList(side);
        int seen = 0;
        for (int i = 0; i < targets.size(); i++) {
            if (!targets.get(i).isRegion()) continue;
            if (seen++ == index) {
                targets.remove(i);
                return true;
            }
        }
        return false;
    }

    public void clearSpawnTargets(TeamSide side) {
        targetList(side).clear();
    }

    public void clearSpawnRegions(TeamSide side) {
        targetList(side).removeIf(SpawnTarget::isRegion);
    }

    @Nullable public CaptureRegion randomSpawnRegion(TeamSide side) {
        List<CaptureRegion> regions = targetList(side).stream().filter(SpawnTarget::isRegion)
                .map(SpawnTarget::region).toList();
        return regions.isEmpty() ? null : regions.get(ThreadLocalRandom.current().nextInt(regions.size()));
    }

    public boolean hasSpawns(TeamSide side) {
        return !targetList(side).isEmpty();
    }

    public List<TeamSide> enabledTeams() {
        return TeamSide.PLAYABLE.stream().filter(this::hasSpawns).toList();
    }
    public boolean configured() { return lobby != null && enabledTeams().size() >= 2; }
    public DominationMapConfig domination() { return domination; }
    public BreakthroughMapConfig breakthrough() { return breakthrough; }
    public CaptureTheFlagMapConfig captureTheFlag() { return captureTheFlag; }
    public MapBuildConfig build() { return build; }
    public SupplyMapConfig supply() { return supply; }
    public boolean hasLocalConfiguration() {
        return !displayName.equals(id) || lobby != null || enabledTeams().size() > 0 || !domination.points().isEmpty()
                || !breakthrough.sectors().isEmpty() || !breakthrough.vehicles().isEmpty()
                || !captureTheFlag.homes().isEmpty() || !captureTheFlag.forwardFlags().isEmpty()
                || build.region() != null || build.snapshotSaved() || supply.configured()
                || TeamSide.PLAYABLE.stream().anyMatch(side -> !targetList(side).isEmpty());
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putString("Id", id);
        if (lobby != null) tag.put("Lobby", lobby.save());
        TeamSide.PLAYABLE.forEach(side -> {
            tag.put(spawnKey(side), SpawnTarget.saveList(targetList(side)));
            // Always write the legacy region list as empty: MapConfigRegistry
            // merges omitted JSON keys, and an old non-empty region list would
            // otherwise be loaded again beside the unified target list.
            tag.put(spawnRegionKey(side), new ListTag());
        });
        tag.put("Domination", domination.save());
        tag.put("Breakthrough", breakthrough.save());
        tag.put("CaptureTheFlag", captureTheFlag.save());
        tag.put("Build", build.save());
        tag.put("Supply", supply.save());
        return tag;
    }

    public static ArenaMap load(CompoundTag tag) {
        ArenaMap map = new ArenaMap(tag.getString("Id"));
        if (tag.contains("Lobby")) map.lobby = ArenaPosition.load(tag.getCompound("Lobby"));
        TeamSide.PLAYABLE.forEach(side -> {
            // New unified lists also read old ArenaPosition entries (no Type key).
            SpawnTarget.loadList(tag, spawnKey(side), map.targetList(side));
            loadLegacyRegions(tag, spawnRegionKey(side), map.targetList(side));
        });
        // Data version 2 maps stored one spawn per red/blue side.
        if (map.spawns(TeamSide.RED).isEmpty() && tag.contains("RedSpawn")) {
            map.addSpawn(TeamSide.RED, ArenaPosition.load(tag.getCompound("RedSpawn")));
        }
        if (map.spawns(TeamSide.BLUE).isEmpty() && tag.contains("BlueSpawn")) {
            map.addSpawn(TeamSide.BLUE, ArenaPosition.load(tag.getCompound("BlueSpawn")));
        }
        if (tag.contains("Domination")) map.domination = DominationMapConfig.load(tag.getCompound("Domination"));
        if (tag.contains("Breakthrough")) map.breakthrough = BreakthroughMapConfig.load(tag.getCompound("Breakthrough"));
        if (tag.contains("CaptureTheFlag")) map.captureTheFlag = CaptureTheFlagMapConfig.load(tag.getCompound("CaptureTheFlag"));
        if (tag.contains("Build")) map.build = MapBuildConfig.load(tag.getCompound("Build"));
        if (tag.contains("Supply")) map.supply = SupplyMapConfig.load(tag.getCompound("Supply"));
        return map;
    }

    private List<SpawnTarget> targetList(TeamSide side) {
        List<SpawnTarget> targets = spawnTargets.get(side);
        if (targets == null) throw new IllegalArgumentException("Not a playable team: " + side);
        return targets;
    }

    private static String spawnKey(TeamSide side) {
        return Character.toUpperCase(side.id().charAt(0)) + side.id().substring(1) + "Spawns";
    }

    private static String spawnRegionKey(TeamSide side) {
        return Character.toUpperCase(side.id().charAt(0)) + side.id().substring(1) + "SpawnRegions";
    }

    private static void loadLegacyRegions(CompoundTag tag, String key, List<SpawnTarget> destination) {
        if (!tag.contains(key, Tag.TAG_LIST)) return;
        ListTag list = tag.getList(key, Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size() && destination.size() < SpawnTarget.MAX_TARGETS_PER_POOL; i++) {
            try {
                destination.add(SpawnTarget.region(CaptureRegion.load(list.getCompound(i))));
            } catch (IllegalArgumentException ignored) {
                // Ignore malformed regions instead of making the world unloadable.
            }
        }
    }
}
