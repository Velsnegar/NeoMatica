package com.github.lunatrius.schematica.mixin;

import com.github.lunatrius.schematica.client.render.SchematicRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** NeoForge has no client event for changed blocks, and the highlights must follow them. */
@Mixin(LevelRenderer.class)
abstract class LevelRendererMixin {
    @Inject(method = "blockChanged", at = @At("HEAD"))
    private void schematica$blockChanged(final BlockGetter level, final BlockPos pos, final BlockState oldState, final BlockState newState,
            final int flags, final CallbackInfo ci) {
        SchematicRenderer.onWorldBlockChanged(pos);
    }
}
