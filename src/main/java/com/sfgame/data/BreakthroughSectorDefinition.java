package com.sfgame.data;

import com.sfgame.game.StartIssue;
import com.sfgame.game.TeamSide;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

public final class BreakthroughSectorDefinition {
    public static final int MAX_POINTS = 16;
    private final String id;
    private int order;
    private final List<CapturePointDefinition> points = new ArrayList<>();
    private final List<SpawnTarget> attackerSpawns = new ArrayList<>();
    private final List<SpawnTarget> defenderSpawns = new ArrayList<>();

    public BreakthroughSectorDefinition(String id, int order) {
        this.id = normalizeId(id);
        if (order < 1) throw new IllegalArgumentException("Sector order must be positive");
        this.order = order;
    }

    public String id() { return id; }
    public int order() { return order; }
    public void order(int value) {
        if (value < 1) throw new IllegalArgumentException("Sector order must be positive");
        order = value;
    }
    public List<CapturePointDefinition> points() {
        return points.stream().sorted(Comparator.comparingInt(CapturePointDefinition::order)
                .thenComparing(CapturePointDefinition::id)).toList();
    }
    public Optional<CapturePointDefinition> point(String pointId) {
        String normalized = CapturePointDefinition.normalizeId(pointId);
        return points.stream().filter(point -> point.id().equals(normalized)).findFirst();
    }
    public void addPoint(CapturePointDefinition point) {
        if (points.size() >= MAX_POINTS) throw new IllegalArgumentException("A sector can have at most 16 capture points");
        if (point(point.id()).isPresent()) throw new IllegalArgumentException("Duplicate point id: " + point.id());
        validateNoOverlap(point, null);
        points.add(point);
    }
    public void replacePoint(String pointId, CapturePointDefinition replacement) {
        int index = indexOfPoint(pointId);
        validateNoOverlap(replacement, replacement.id());
        points.set(index, replacement);
    }
    public boolean removePoint(String pointId) {
        String normalized = CapturePointDefinition.normalizeId(pointId);
        return points.removeIf(point -> point.id().equals(normalized));
    }

    public List<SpawnTarget> spawnTargets(boolean attacker) {
        return List.copyOf(attacker ? attackerSpawns : defenderSpawns);
    }
    /** Legacy view containing only dot entries. */
    public List<ArenaPosition> spawns(boolean attacker) {
        return spawnTargets(attacker).stream().filter(SpawnTarget::isDot).map(SpawnTarget::dot).toList();
    }
    public void addSpawnTarget(boolean attacker, SpawnTarget target) {
        SpawnTarget.addBounded(attacker ? attackerSpawns : defenderSpawns, target);
    }
    public void addSpawn(boolean attacker, ArenaPosition position) {
        addSpawnTarget(attacker, SpawnTarget.dot(position));
    }
    public boolean removeSpawnTarget(boolean attacker, int index) {
        List<SpawnTarget> list = attacker ? attackerSpawns : defenderSpawns;
        if (index < 0 || index >= list.size()) return false;
        list.remove(index);
        return true;
    }
    public boolean removeSpawn(boolean attacker, int index) {
        List<SpawnTarget> list = attacker ? attackerSpawns : defenderSpawns;
        int seen = 0;
        for (int i = 0; i < list.size(); i++) {
            if (!list.get(i).isDot()) continue;
            if (seen++ == index) { list.remove(i); return true; }
        }
        return false;
    }
    public void clearSpawns(boolean attacker) { (attacker ? attackerSpawns : defenderSpawns).clear(); }
    @Nullable public ArenaPosition randomSpawn(boolean attacker) {
        List<ArenaPosition> list = spawns(attacker);
        return list.isEmpty() ? null : list.get(java.util.concurrent.ThreadLocalRandom.current().nextInt(list.size()));
    }

    public List<String> validate() {
        return validateIssues(List.of(TeamSide.RED, TeamSide.BLUE)).stream().map(StartIssue::message).toList();
    }

    public List<String> validate(List<TeamSide> teams) {
        return validateIssues(teams).stream().map(StartIssue::message).toList();
    }

    public List<StartIssue> validateIssues(List<TeamSide> teams) {
        List<StartIssue> errors = new ArrayList<>();
        if (points.isEmpty()) {
            errors.add(StartIssue.suggestion("Sector " + id + " needs at least one capture point",
                    "/sfgame sector point add box " + id + " A"));
        }
        if (points.size() > MAX_POINTS) errors.add(StartIssue.of("Sector " + id + " has more than 16 capture points"));
        if (attackerSpawns.isEmpty()) {
            errors.add(StartIssue.suggestion("Sector " + id + " needs an attacker spawn",
                    "/sfgame spawn sector " + id + " attacker add dot"));
        }
        if (defenderSpawns.isEmpty()) {
            errors.add(StartIssue.suggestion("Sector " + id + " needs a defender spawn",
                    "/sfgame spawn sector " + id + " defender add dot"));
        }
        for (CapturePointDefinition point : points) {
            for (TeamSide team : teams) {
                validatePointRespawn(errors, point, team, true);
                validatePointRespawn(errors, point, team, false);
            }
        }
        for (int i = 0; i < points.size(); i++) for (int j = i + 1; j < points.size(); j++) {
            if (points.get(i).region().overlaps(points.get(j).region())) {
                errors.add(StartIssue.of("Sector " + id + " capture points overlap: "
                        + points.get(i).id() + " and " + points.get(j).id()));
            }
        }
        return errors;
    }

    private void validatePointRespawn(List<StartIssue> errors, CapturePointDefinition point,
                                      TeamSide team, boolean inside) {
        PointRespawnDefinition config = point.respawnsFor(team);
        List<SpawnTarget> targets = inside ? config.inside() : config.nearby();
        String label = inside ? "inside respawn" : "nearby contested respawn";
        String slot = inside ? "inside" : "nearby";
        if (targets.isEmpty()) {
            errors.add(StartIssue.suggestion("Sector " + id + " point " + point.id() + " " + team.id()
                            + " needs a " + label + " target",
                    "/sfgame spawn point " + id + " " + point.id() + " " + team.id() + " " + slot + " add dot"));
            return;
        }
        for (SpawnTarget target : targets) {
            if (target.isDot()) {
                ArenaPosition position = target.dot();
                if (!point.region().dimension().equals(position.dimension())) {
                    errors.add(StartIssue.of("Sector " + id + " point " + point.id() + " " + team.id()
                            + " " + label + " must use the point dimension"));
                } else if (inside && !point.region().contains(position)) {
                    errors.add(StartIssue.of("Sector " + id + " point " + point.id() + " " + team.id()
                            + " inside respawn dot must be inside the capture region"));
                }
            } else {
                CaptureRegion region = target.region();
                if (!point.region().dimension().equals(region.dimension())) {
                    errors.add(StartIssue.of("Sector " + id + " point " + point.id() + " " + team.id()
                            + " " + label + " must use the point dimension"));
                } else if (inside && !point.region().containsRegion(region)) {
                    errors.add(StartIssue.of("Sector " + id + " point " + point.id() + " " + team.id()
                            + " inside respawn region must be inside the capture region"));
                }
            }
        }
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putString("Id", id); tag.putInt("Order", order);
        ListTag pointList = new ListTag(); points().forEach(point -> pointList.add(point.save())); tag.put("Points", pointList);
        // Unified target lists reuse the old keys; old readers saw plain positions,
        // while new entries carry a Type discriminator and support regions too.
        tag.put("AttackerSpawns", SpawnTarget.saveList(attackerSpawns));
        tag.put("DefenderSpawns", SpawnTarget.saveList(defenderSpawns));
        return tag;
    }

    public static BreakthroughSectorDefinition load(CompoundTag tag) {
        BreakthroughSectorDefinition sector = new BreakthroughSectorDefinition(tag.getString("Id"), Math.max(1, tag.getInt("Order")));
        if (tag.contains("Points", Tag.TAG_LIST)) {
            ListTag list = tag.getList("Points", Tag.TAG_COMPOUND);
            for (int i = 0; i < Math.min(MAX_POINTS, list.size()); i++) {
                try { sector.addPoint(CapturePointDefinition.load(list.getCompound(i))); } catch (IllegalArgumentException ignored) { }
            }
        }
        SpawnTarget.loadList(tag, "AttackerSpawns", sector.attackerSpawns);
        SpawnTarget.loadList(tag, "DefenderSpawns", sector.defenderSpawns);
        return sector;
    }

    public static String normalizeId(String value) {
        return SFGameId.normalizeCaseSensitive(value, "sector");
    }

    private int indexOfPoint(String pointId) {
        String normalized = CapturePointDefinition.normalizeId(pointId);
        for (int i = 0; i < points.size(); i++) if (points.get(i).id().equals(normalized)) return i;
        throw new IllegalArgumentException("Unknown capture point: " + pointId);
    }
    private void validateNoOverlap(CapturePointDefinition candidate, String ignoredId) {
        for (CapturePointDefinition existing : points) {
            if (existing.id().equals(ignoredId)) continue;
            if (candidate.region().overlaps(existing.region())) throw new IllegalArgumentException("Capture point overlaps " + existing.id());
        }
    }
}
