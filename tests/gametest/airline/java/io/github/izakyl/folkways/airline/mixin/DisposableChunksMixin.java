package io.github.izakyl.folkways.airline.mixin;

import io.github.izakyl.folkways.airline.AirlineTestArea;
import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import net.minecraft.gametest.framework.GameTestServer;
import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.ChunkAccess;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** GameTest-only: shutdown resets ServerLevel.noSave, including for disposable survey terrain. */
@Mixin(ChunkMap.class)
public abstract class DisposableChunksMixin {
    @Shadow
    @Final
    private ServerLevel level;

    @Shadow
    @Final
    private Long2ObjectLinkedOpenHashMap<ChunkHolder> pendingUnloads;

    // A later survey can reclaim a holder while its old unload callback is still queued.
    // Vanilla retries before checking ownership, even if that holder is generating again.
    @Inject(method = "scheduleUnload", at = @At("HEAD"), cancellable = true)
    private void airline$skipReclaimedHolder(long pos, ChunkHolder holder, CallbackInfo callback) {
        if (level.getServer() instanceof GameTestServer && pendingUnloads.get(pos) != holder) {
            callback.cancel();
        }
    }

    // stopServer supplies an unlimited budget. A completed save future can queue its own
    // retry indefinitely while generation still needs the server thread. Yield to the
    // outer shutdown loop so it can run those tasks, then drain the remaining unloads.
    @ModifyVariable(method = "processUnloads", at = @At("HEAD"), argsOnly = true)
    private BooleanSupplier airline$yieldDuringShutdown(BooleanSupplier hasTime) {
        if (!(level.getServer() instanceof GameTestServer server) || !server.isStopped()) {
            return hasTime;
        }
        long started = System.nanoTime();
        return () -> System.nanoTime() - started < TimeUnit.MILLISECONDS.toNanos(10) && hasTime.getAsBoolean();
    }

    @Inject(method = "save", at = @At("HEAD"), cancellable = true)
    private void airline$discardDisposableTerrain(ChunkAccess chunk, CallbackInfoReturnable<Boolean> callback) {
        if (level.getServer() instanceof GameTestServer && !AirlineTestArea.shouldSave(level, chunk.getPos())) {
            chunk.setUnsaved(false);
            callback.setReturnValue(false);
        }
    }

    @Inject(method = "saveAllChunks", at = @At("HEAD"), cancellable = true)
    private void airline$skipDisposableTerrain(boolean flush, CallbackInfo callback) {
        if (level.getServer() instanceof GameTestServer) {
            callback.cancel();
        }
    }
}
