package com.qshop.mixin;

import com.qshop.compat.CobbleDollarsCompat;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.world.entity.Entity;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Mirrors the notification, not the state; Vanilla already syncs CobbleDollars' data field. */
@Mixin(SynchedEntityData.class)
abstract class SynchedEntityDataMixin {
    @Shadow @Final private Entity entity;

    @Inject(method = "set(Lnet/minecraft/network/syncher/EntityDataAccessor;Ljava/lang/Object;Z)V",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/world/entity/Entity;onSyncedDataUpdated(Lnet/minecraft/network/syncher/EntityDataAccessor;)V",
                    shift = At.Shift.AFTER))
    private <T> void qshop$onNativeBalanceChange(EntityDataAccessor<T> key, T value, boolean force, CallbackInfo ci) {
        if (entity instanceof ServerPlayer player) CobbleDollarsCompat.onBalanceDataChanged(player, key);
    }
}
