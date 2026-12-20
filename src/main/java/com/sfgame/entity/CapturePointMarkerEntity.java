package com.sfgame.entity;

import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;

/** Distinct text-display entity so the client can recognize capture point labels. */
public final class CapturePointMarkerEntity extends Display.TextDisplay {
    public CapturePointMarkerEntity(EntityType<? extends CapturePointMarkerEntity> type, Level level) {
        super(type, level);
        setNoGravity(true);
        setInvulnerable(true);
        setSilent(true);
    }
}
