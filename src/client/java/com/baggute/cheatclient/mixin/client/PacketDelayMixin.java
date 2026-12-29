package com.baggute.cheatclient.mixin.client;

import com.baggute.cheatclient.module.combat.BacktrackBuffer;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundEntityPositionSyncPacket;
import net.minecraft.network.protocol.game.ClientboundMoveEntityPacket;
import net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket;
import net.minecraft.network.protocol.game.ClientboundTeleportEntityPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPacketListener.class)
public class PacketDelayMixin {
    @Inject(method = "handleMoveEntity", at = @At("HEAD"), cancellable = true)
    private void utilityclient$delay(ClientboundMoveEntityPacket packet, CallbackInfo ci) {
        if (BacktrackBuffer.intercept(packet)) ci.cancel();
    }

    // Each packet handler takes its own packet type; Mixin requires the handler
    // parameters to match the target descriptor, so these cannot share one method.
    @Inject(method = "handleEntityPositionSync", at = @At("HEAD"))
    private void utilityclient$flushPositionSync(ClientboundEntityPositionSyncPacket packet, CallbackInfo ci) {
        BacktrackBuffer.flush();
    }

    @Inject(method = "handleTeleportEntity", at = @At("HEAD"))
    private void utilityclient$flushTeleport(ClientboundTeleportEntityPacket packet, CallbackInfo ci) {
        BacktrackBuffer.flush();
    }

    @Inject(method = "handleRemoveEntities", at = @At("HEAD"))
    private void utilityclient$flushRemove(ClientboundRemoveEntitiesPacket packet, CallbackInfo ci) {
        BacktrackBuffer.flush();
    }
}
