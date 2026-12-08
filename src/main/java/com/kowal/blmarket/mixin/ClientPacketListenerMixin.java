package com.kowal.blmarket.mixin;

import com.kowal.blmarket.Session;
import net.minecraft.client.multiplayer.ClientPacketListener;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Forge 1.20.1 has no client event for outgoing commands, so hook ClientPacketListener.sendCommand
 * (SRG m_246623_, the production name; there is no refmap) to pick up /login and /register.
 */
@Mixin(value = ClientPacketListener.class, remap = false)
public abstract class ClientPacketListenerMixin {
    @Inject(method = "m_246623_", at = @At("HEAD"), require = 0)
    private void blmarket$onSendCommand(String command, CallbackInfo ci) {
        Session.onCommand(command);
    }
}
