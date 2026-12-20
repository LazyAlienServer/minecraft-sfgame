package com.sfgame.data;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.List;

/** Per-team point respawn pools. */
public record PointRespawnDefinition(List<SpawnTarget> inside, List<SpawnTarget> nearby) {
    public PointRespawnDefinition {
        inside = SpawnTarget.immutableCopy(inside);
        nearby = SpawnTarget.immutableCopy(nearby);
    }

    public static PointRespawnDefinition empty() {
        return new PointRespawnDefinition(List.of(), List.of());
    }

    public boolean hasInside() { return !inside.isEmpty(); }
    public boolean hasNearby() { return !nearby.isEmpty(); }
    public boolean configured() { return hasInside() && hasNearby(); }

    public PointRespawnDefinition withInside(List<SpawnTarget> targets) {
        return new PointRespawnDefinition(targets, nearby);
    }

    public PointRespawnDefinition withNearby(List<SpawnTarget> targets) {
        return new PointRespawnDefinition(inside, targets);
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.put("Inside", SpawnTarget.saveList(inside));
        tag.put("Nearby", SpawnTarget.saveList(nearby));
        return tag;
    }

    public static PointRespawnDefinition load(CompoundTag tag) {
        List<SpawnTarget> inside = new ArrayList<>();
        List<SpawnTarget> nearby = new ArrayList<>();
        SpawnTarget.loadList(tag, "Inside", inside);
        SpawnTarget.loadList(tag, "Nearby", nearby);
        return new PointRespawnDefinition(inside, nearby);
    }
}
