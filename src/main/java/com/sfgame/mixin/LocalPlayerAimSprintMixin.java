package com.sfgame.mixin;

import com.tacz.guns.api.client.gameplay.IClientPlayerGunOperator;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Keeps the local player out of the sprint state while aiming a TACZ gun.
 * TACZ's sprint gate depends on the server-synced aim flag, which can lag or
 * miss a tick; the local aim flag updates immediately and drives the gun
 * animation, so cancelling sprint here prevents the sprint pose/camera sway
 * from blending into ADS.
 */
@Mixin(LivingEntity.class)
public abstract class LocalPlayerAimSprintMixin {
    @Inject(method = "setSprinting(Z)V", at = @At("HEAD"), cancellable = true)
    private void sfgame$blockSprintWhileAiming(boolean sprinting, CallbackInfo callback) {
        if (!sprinting) return;
        if ((Object) this instanceof Player player && player.isPassenger()) {
            Entity vehicle = player.getVehicle();
            if (vehicle != null && !vehicle.canSprint()) {
                callback.cancel();
                return;
            }
        }
        if ((Object) this instanceof IClientPlayerGunOperator operator && operator.isAim()) {
            callback.cancel();
        }
    }
}
