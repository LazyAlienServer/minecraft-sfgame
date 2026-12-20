package com.sfgame.data;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/** One entry in a spawn or respawn target pool: either a fixed point or a region. */
public record SpawnTarget(@Nullable ArenaPosition dot, @Nullable CaptureRegion region) {
    public static final int MAX_TARGETS_PER_POOL = 32;

    public SpawnTarget {
        if ((dot == null) == (region == null)) {
            throw new IllegalArgumentException("Spawn target must be either a dot or a region");
        }
    }

    public static SpawnTarget dot(ArenaPosition position) {
        if (position == null) throw new IllegalArgumentException("Spawn dot is required");
        return new SpawnTarget(position, null);
    }

    public static SpawnTarget region(CaptureRegion region) {
        if (region == null) throw new IllegalArgumentException("Spawn region is required");
        return new SpawnTarget(null, region);
    }

    public boolean isDot() { return dot != null; }
    public boolean isRegion() { return region != null; }
    public String dimension() { return dot != null ? dot.dimension() : region.dimension(); }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        if (dot != null) {
            tag.putString("Type", "dot");
            tag.put("Position", dot.save());
        } else {
            tag.putString("Type", "region");
            tag.put("Region", region.save());
        }
        return tag;
    }

    /** Also accepts legacy position compounds that predate the {@code Type} discriminator. */
    public static SpawnTarget load(CompoundTag tag) {
        String type = tag.getString("Type");
        if (type == null || type.isBlank()) return dot(ArenaPosition.load(tag));
        return switch (type) {
            case "dot" -> dot(ArenaPosition.load(tag.getCompound("Position")));
            case "region" -> region(CaptureRegion.load(tag.getCompound("Region")));
            default -> throw new IllegalArgumentException("Unknown spawn target type: " + type);
        };
    }

    public static ListTag saveList(List<SpawnTarget> targets) {
        ListTag list = new ListTag();
        targets.forEach(target -> list.add(target.save()));
        return list;
    }

    public static void loadList(CompoundTag parent, String key, List<SpawnTarget> destination) {
        if (!parent.contains(key, Tag.TAG_LIST)) return;
        ListTag list = parent.getList(key, Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size() && destination.size() < MAX_TARGETS_PER_POOL; i++) {
            try {
                destination.add(load(list.getCompound(i)));
            } catch (IllegalArgumentException ignored) {
                // Ignore malformed entries instead of making the world unloadable.
            }
        }
    }

    public static List<SpawnTarget> immutableCopy(List<SpawnTarget> targets) {
        return List.copyOf(targets == null ? List.of() : targets);
    }

    public static void addBounded(List<SpawnTarget> targets, SpawnTarget target) {
        if (targets.size() >= MAX_TARGETS_PER_POOL) {
            throw new IllegalArgumentException("A spawn/respawn pool can have at most "
                    + MAX_TARGETS_PER_POOL + " targets");
        }
        targets.add(target);
    }

    public static List<SpawnTarget> mutableCopy(List<SpawnTarget> targets) {
        return new ArrayList<>(targets == null ? List.of() : targets);
    }
}
