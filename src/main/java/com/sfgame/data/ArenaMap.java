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
    private final Map<TeamSide, List<ArenaPosition>> spawns = new EnumMap<>(TeamSide.class);
    private final Map<TeamSide, List<BoxCaptureRegion>> spawnRegions = new EnumMap<>(TeamSide.class);
    private DominationMapConfig domination = new DominationMapConfig();
    private BreakthroughMapConfig breakthrough = new BreakthroughMapConfig();
    private CaptureTheFlagMapConfig captureTheFlag = new CaptureTheFlagMapConfig();
    private MapBuildConfig build = new MapBuildConfig();
    private SupplyMapConfig supply = new SupplyMapConfig();

    public ArenaMap(String id) {
        this.id = SFGameId.normalize(id);
        this.displayName = this.id;
        TeamSide.PLAYABLE.forEach(side -> {
            spawns.put(side, new ArrayList<>());
            spawnRegions.put(side, new ArrayList<>());
        });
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
    public List<ArenaPosition> spawns(TeamSide side) { return Collections.unmodifiableList(spawnList(side)); }
    public void addSpawn(TeamSide side, ArenaPosition value) { spawnList(side).add(value); }
    public boolean removeSpawn(TeamSide side, int index) {
        List<ArenaPosition> positions = spawnList(side);
        if (index < 0 || index >= positions.size()) return false;
        positions.remove(index);
        return true;
    }
    public void clearSpawns(TeamSide side) { spawnList(side).clear(); }
    @Nullable public ArenaPosition randomSpawn(TeamSide side) {
        List<ArenaPosition> positions = spawnList(side);
        return positions.isEmpty() ? null : positions.get(ThreadLocalRandom.current().nextInt(positions.size()));
    }
    public List<BoxCaptureRegion> spawnRegions(TeamSide side) {
        return Collections.unmodifiableList(spawnRegionList(side));
    }
    public boolean hasSpawns(TeamSide side) {
        return !spawnList(side).isEmpty() || !spawnRegionList(side).isEmpty();
    }
    public void addSpawnRegion(TeamSide side, BoxCaptureRegion region) {
        if (region == null) throw new IllegalArgumentException("Spawn region is required");
        List<BoxCaptureRegion> regions = spawnRegionList(side);
        if (regions.size() >= MAX_SPAWN_REGIONS) {
            throw new IllegalArgumentException("A team can have at most " + MAX_SPAWN_REGIONS + " spawn regions");
        }
        regions.add(region);
    }
    public boolean removeSpawnRegion(TeamSide side, int index) {
        List<BoxCaptureRegion> regions = spawnRegionList(side);
        if (index < 0 || index >= regions.size()) return false;
        regions.remove(index);
        return true;
    }
    public void clearSpawnRegions(TeamSide side) {
        spawnRegionList(side).clear();
    }
    @Nullable public BoxCaptureRegion randomSpawnRegion(TeamSide side) {
        List<BoxCaptureRegion> regions = spawnRegionList(side);
        return regions.isEmpty() ? null : regions.get(ThreadLocalRandom.current().nextInt(regions.size()));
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
                || TeamSide.PLAYABLE.stream().anyMatch(side -> !spawnRegionList(side).isEmpty());
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putString("Id", id);
        if (lobby != null) tag.put("Lobby", lobby.save());
        TeamSide.PLAYABLE.forEach(side -> {
            tag.put(spawnKey(side), savePositions(spawnList(side)));
            // Always write the list, even when empty: MapConfigRegistry.saveMap
            // merges omitted JSON keys, so an absent list would resurrect a
            // cleared region on the next reload.
            tag.put(spawnRegionKey(side), saveRegions(spawnRegionList(side)));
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
            loadPositions(tag, spawnKey(side), map.spawnList(side));
            loadRegions(tag, spawnRegionKey(side), map.spawnRegionList(side));
        });
        // Data version 2 maps stored one spawn per red/blue side.
        if (map.spawnList(TeamSide.RED).isEmpty() && tag.contains("RedSpawn")) {
            map.addSpawn(TeamSide.RED, ArenaPosition.load(tag.getCompound("RedSpawn")));
        }
        if (map.spawnList(TeamSide.BLUE).isEmpty() && tag.contains("BlueSpawn")) {
            map.addSpawn(TeamSide.BLUE, ArenaPosition.load(tag.getCompound("BlueSpawn")));
        }
        if (tag.contains("Domination")) map.domination = DominationMapConfig.load(tag.getCompound("Domination"));
        if (tag.contains("Breakthrough")) map.breakthrough = BreakthroughMapConfig.load(tag.getCompound("Breakthrough"));
        if (tag.contains("CaptureTheFlag")) map.captureTheFlag = CaptureTheFlagMapConfig.load(tag.getCompound("CaptureTheFlag"));
        if (tag.contains("Build")) map.build = MapBuildConfig.load(tag.getCompound("Build"));
        if (tag.contains("Supply")) map.supply = SupplyMapConfig.load(tag.getCompound("Supply"));
        return map;
    }

    private List<ArenaPosition> spawnList(TeamSide side) {
        List<ArenaPosition> positions = spawns.get(side);
        if (positions == null) throw new IllegalArgumentException("Not a playable team: " + side);
        return positions;
    }

    private List<BoxCaptureRegion> spawnRegionList(TeamSide side) {
        List<BoxCaptureRegion> regions = spawnRegions.get(side);
        if (regions == null) throw new IllegalArgumentException("Not a playable team: " + side);
        return regions;
    }

    private static String spawnKey(TeamSide side) {
        return Character.toUpperCase(side.id().charAt(0)) + side.id().substring(1) + "Spawns";
    }

    private static String spawnRegionKey(TeamSide side) {
        return Character.toUpperCase(side.id().charAt(0)) + side.id().substring(1) + "SpawnRegions";
    }

    private static ListTag saveRegions(List<BoxCaptureRegion> regions) {
        ListTag list = new ListTag();
        regions.forEach(region -> list.add(region.save()));
        return list;
    }

    private static void loadRegions(CompoundTag tag, String key, List<BoxCaptureRegion> destination) {
        if (!tag.contains(key, Tag.TAG_LIST)) return;
        ListTag list = tag.getList(key, Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size() && destination.size() < MAX_SPAWN_REGIONS; i++) {
            try {
                destination.add(BoxCaptureRegion.load(list.getCompound(i)));
            } catch (IllegalArgumentException ignored) {
                // Ignore malformed regions instead of making the world unloadable.
            }
        }
    }

    private static ListTag savePositions(List<ArenaPosition> positions) {
        ListTag list = new ListTag();
        positions.forEach(position -> list.add(position.save()));
        return list;
    }

    private static void loadPositions(CompoundTag tag, String key, List<ArenaPosition> destination) {
        if (!tag.contains(key, Tag.TAG_LIST)) return;
        ListTag list = tag.getList(key, Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) destination.add(ArenaPosition.load(list.getCompound(i)));
    }
}
