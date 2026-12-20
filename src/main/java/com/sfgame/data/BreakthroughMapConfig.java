package com.sfgame.data;

import com.sfgame.game.StartIssue;
import com.sfgame.game.TeamSide;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

public final class BreakthroughMapConfig {
    public static final int MAX_SECTORS = 16;
    public static final int MAX_VEHICLES = 16;
    private BreakthroughVariant variant = BreakthroughVariant.NORMAL;
    private int legs = 1;
    private TeamSide attacker = TeamSide.RED;
    private TeamSide defender = TeamSide.BLUE;
    private final List<BreakthroughSectorDefinition> sectors = new ArrayList<>();
    private final List<BreakthroughVehicleDefinition> vehicles = new ArrayList<>();

    public BreakthroughVariant variant() { return variant; }
    public void variant(BreakthroughVariant value) { variant = value == null ? BreakthroughVariant.NORMAL : value; }
    public int legs() { return legs; }
    public void legs(int value) {
        if (value != 1 && value != 2) throw new IllegalArgumentException("Breakthrough legs must be 1 or 2");
        legs = value;
    }
    public TeamSide attacker() { return attacker; }
    public TeamSide defender() { return defender; }
    public void roles(TeamSide attacker, TeamSide defender) {
        if (attacker == null || defender == null || attacker == TeamSide.NONE || defender == TeamSide.NONE || attacker == defender) {
            throw new IllegalArgumentException("Attacker and defender must be different playable teams");
        }
        this.attacker = attacker; this.defender = defender;
    }
    public List<TeamSide> teams() { return List.of(attacker, defender); }
    public List<BreakthroughSectorDefinition> sectors() {
        return sectors.stream().sorted(Comparator.comparingInt((BreakthroughSectorDefinition sector) -> sector.order())
                .thenComparing(BreakthroughSectorDefinition::id)).toList();
    }
    public Optional<BreakthroughSectorDefinition> sector(String id) {
        String normalized = BreakthroughSectorDefinition.normalizeId(id);
        return sectors.stream().filter(sector -> sector.id().equals(normalized)).findFirst();
    }
    public void addSector(BreakthroughSectorDefinition sector) {
        if (sectors.size() >= MAX_SECTORS) throw new IllegalArgumentException("A map can have at most 16 sectors");
        if (sector(sector.id()).isPresent()) throw new IllegalArgumentException("Duplicate sector id: " + sector.id());
        sectors.add(sector);
    }
    public boolean removeSector(String id) {
        String normalized = BreakthroughSectorDefinition.normalizeId(id);
        return sectors.removeIf(sector -> sector.id().equals(normalized));
    }
    public void clear() { sectors.clear(); }
    public List<BreakthroughVehicleDefinition> vehicles() {
        return vehicles.stream().sorted(java.util.Comparator.comparing(BreakthroughVehicleDefinition::id)).toList();
    }
    public Optional<BreakthroughVehicleDefinition> vehicle(String id) {
        String normalized = SFGameId.normalize(id);
        return vehicles.stream().filter(vehicle -> vehicle.id().equals(normalized)).findFirst();
    }
    public void addVehicle(BreakthroughVehicleDefinition vehicle) {
        if (vehicles.size() >= MAX_VEHICLES) throw new IllegalArgumentException("A map can have at most 16 vehicles");
        if (vehicle(vehicle.id()).isPresent()) throw new IllegalArgumentException("Duplicate vehicle id: " + vehicle.id());
        vehicles.add(vehicle);
    }
    public boolean removeVehicle(String id) {
        String normalized = SFGameId.normalize(id);
        return vehicles.removeIf(vehicle -> vehicle.id().equals(normalized));
    }
    public void clearVehicles() { vehicles.clear(); }
    public boolean configured() { return validate().isEmpty(); }
    public List<String> validate() {
        return validateIssues().stream().map(StartIssue::message).toList();
    }
    public List<StartIssue> validateIssues() {
        return validateIssues(attacker == TeamSide.NONE || defender == TeamSide.NONE || attacker == defender
                ? List.of(TeamSide.RED, TeamSide.BLUE) : teams());
    }

    public List<StartIssue> validateIssues(List<TeamSide> respawnTeams) {
        List<StartIssue> errors = new ArrayList<>();
        if (attacker == TeamSide.NONE || defender == TeamSide.NONE || attacker == defender) errors.add(StartIssue.of("Breakthrough needs different attacker and defender teams"));
        if (sectors.isEmpty()) {
            errors.add(StartIssue.suggestion("Breakthrough map needs at least one sector",
                    "/sfgame sector add"));
        }
        if (sectors.size() > MAX_SECTORS) errors.add(StartIssue.of("Breakthrough map has more than 16 sectors"));
        if (vehicles.size() > MAX_VEHICLES) errors.add(StartIssue.of("Breakthrough map has more than 16 vehicles"));
        List<TeamSide> configuredTeams = respawnTeams == null || respawnTeams.isEmpty()
                ? List.of(TeamSide.RED, TeamSide.BLUE) : respawnTeams;
        sectors().forEach(sector -> errors.addAll(sector.validateIssues(configuredTeams)));
        vehicles.forEach(vehicle -> {
            if (vehicle.spawn() == null) errors.add(StartIssue.of("Vehicle " + vehicle.id() + " needs a spawn position"));
            if (vehicle.respawnSeconds() < 1 || vehicle.respawnSeconds() > 3600) {
                errors.add(StartIssue.of("Vehicle " + vehicle.id() + " respawn seconds must be between 1 and 3600"));
            }
            if (vehicle.health() != 0.0D && (vehicle.health() < BreakthroughVehicleDefinition.MIN_HEALTH
                    || vehicle.health() > BreakthroughVehicleDefinition.MAX_HEALTH)) {
                errors.add(StartIssue.of("Vehicle " + vehicle.id() + " health must be between "
                        + (long) BreakthroughVehicleDefinition.MIN_HEALTH + " and "
                        + (long) BreakthroughVehicleDefinition.MAX_HEALTH));
            }
        });
        return errors;
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putString("Variant", variant.name()); tag.putInt("Legs", legs);
        tag.putString("Attacker", attacker.id()); tag.putString("Defender", defender.id());
        ListTag list = new ListTag(); sectors().forEach(sector -> list.add(sector.save())); tag.put("Sectors", list);
        ListTag vehicleList = new ListTag(); vehicles().forEach(vehicle -> vehicleList.add(vehicle.save())); tag.put("Vehicles", vehicleList);
        return tag;
    }
    public static BreakthroughMapConfig load(CompoundTag tag) {
        BreakthroughMapConfig config = new BreakthroughMapConfig();
        try { config.variant = BreakthroughVariant.valueOf(tag.getString("Variant")); } catch (IllegalArgumentException ignored) { }
        if (tag.contains("Legs")) config.legs = tag.getInt("Legs") == 2 ? 2 : 1;
        TeamSide attacker = TeamSide.fromId(tag.getString("Attacker"));
        TeamSide defender = TeamSide.fromId(tag.getString("Defender"));
        if (attacker != TeamSide.NONE && defender != TeamSide.NONE && attacker != defender) config.roles(attacker, defender);
        if (tag.contains("Sectors", Tag.TAG_LIST)) {
            ListTag list = tag.getList("Sectors", Tag.TAG_COMPOUND);
            for (int i = 0; i < Math.min(MAX_SECTORS, list.size()); i++) {
                try { config.addSector(BreakthroughSectorDefinition.load(list.getCompound(i))); } catch (IllegalArgumentException ignored) { }
            }
        }
        if (tag.contains("Vehicles", Tag.TAG_LIST)) {
            ListTag list = tag.getList("Vehicles", Tag.TAG_COMPOUND);
            for (int i = 0; i < Math.min(MAX_VEHICLES, list.size()); i++) {
                try { config.addVehicle(BreakthroughVehicleDefinition.load(list.getCompound(i))); }
                catch (IllegalArgumentException ignored) { }
            }
        }
        return config;
    }
}
