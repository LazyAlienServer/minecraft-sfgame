package com.sfgame.registry;

import com.sfgame.SFGame;
import com.sfgame.entity.CapturePointMarkerEntity;
import com.sfgame.entity.DeployableBeaconEntity;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.RegistryObject;

public final class ModEntities {
    public static final DeferredRegister<EntityType<?>> ENTITY_TYPES =
            DeferredRegister.create(Registries.ENTITY_TYPE, SFGame.MOD_ID);

    public static final RegistryObject<EntityType<DeployableBeaconEntity>> RESPAWN_BEACON =
            ENTITY_TYPES.register("respawn_beacon", () -> EntityType.Builder
                    .of(DeployableBeaconEntity::new, MobCategory.MISC)
                    .sized(DeployableBeaconEntity.HITBOX_WIDTH, DeployableBeaconEntity.HITBOX_HEIGHT)
                    .clientTrackingRange(64)
                    .updateInterval(1)
                    .build(SFGame.MOD_ID + ":respawn_beacon"));

    public static final RegistryObject<EntityType<CapturePointMarkerEntity>> CAPTURE_POINT_MARKER =
            ENTITY_TYPES.register("capture_point_marker", () -> EntityType.Builder
                    .of(CapturePointMarkerEntity::new, MobCategory.MISC)
                    .sized(0.0F, 0.0F)
                    .clientTrackingRange(10)
                    .updateInterval(1)
                    .build(SFGame.MOD_ID + ":capture_point_marker"));

    private ModEntities() { }
}
