package io.github.izakyl.folkways.assistant.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.izakyl.folkways.assistant.sandbox.Sandbox;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ServerChunkCache.class)
abstract class SandboxTickMixin {
    @Shadow @Final ServerLevel level;

    // Vanilla skips random ticks without nearby players, even in ticketed chunks.
    @WrapOperation(method = "tickChunks", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/ChunkMap;anyPlayerCloseEnoughForSpawning(Lnet/minecraft/world/level/ChunkPos;)Z"))
    private boolean folkways$tickHeld(ChunkMap map, ChunkPos chunk, Operation<Boolean> nearPlayer) {
        return Sandbox.ticks(level, chunk) || nearPlayer.call(map, chunk);
    }
}
