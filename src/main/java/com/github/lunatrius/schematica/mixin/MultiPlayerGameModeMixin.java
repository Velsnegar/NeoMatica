package com.github.lunatrius.schematica.mixin;

import com.github.lunatrius.schematica.client.printer.Digger;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The game stops breaking a block in every tick in which the player does not hold the button, but the printer never does. */
@Mixin(MultiPlayerGameMode.class)
abstract class MultiPlayerGameModeMixin {
    @Inject(method = "stopDestroyBlock", at = @At("HEAD"), cancellable = true)
    private void schematica$stopDestroyBlock(final CallbackInfo ci) {
        if (Digger.isDigging()) {
            ci.cancel();
        }
    }
}
