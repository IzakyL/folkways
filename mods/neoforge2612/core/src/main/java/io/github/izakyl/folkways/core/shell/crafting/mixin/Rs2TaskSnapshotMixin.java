package io.github.izakyl.folkways.core.shell.crafting.mixin;

import com.mojang.serialization.Codec;
import com.refinedmods.refinedstorage.api.autocrafting.task.TaskSnapshot;
import io.github.izakyl.folkways.core.base.GameRuntime;
import io.github.izakyl.folkways.core.shell.rs2.TaskSnapshots;
import net.minecraft.nbt.NbtOps;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets = "com.refinedmods.refinedstorage.common.autocrafting.autocrafter.TaskSnapshotCodecs", remap = false)
public abstract class Rs2TaskSnapshotMixin {
    @Shadow @Final
    private static Codec<TaskSnapshot> CODEC;

    @Inject(method = "<clinit>", at = @At("TAIL"))
    private static void folkways$bind(CallbackInfo callback) {
        TaskSnapshots.install(snapshot -> {
            var ops = GameRuntime.currentServer().registryAccess().createSerializationContext(NbtOps.INSTANCE);
            return CODEC.encodeStart(ops, snapshot).getOrThrow().asCompound().orElseThrow();
        }, data -> {
            var ops = GameRuntime.currentServer().registryAccess().createSerializationContext(NbtOps.INSTANCE);
            return CODEC.parse(ops, data).getOrThrow();
        });
    }
}
