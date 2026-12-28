package io.github.izakyl.folkways.core.mixin;

import com.refinedmods.refinedstorage.api.autocrafting.ICraftingManager;
import com.refinedmods.refinedstorage.api.autocrafting.ICraftingPatternContainer;
import com.refinedmods.refinedstorage.api.autocrafting.task.ICraftingTask;
import io.github.izakyl.folkways.core.shell.crafting.NetworkTask;
import io.github.izakyl.folkways.core.shell.rs2.ColonyCrafter;
import io.github.izakyl.folkways.core.shell.rs2.TaskCompletions;
import java.util.List;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "com.refinedmods.refinedstorage.apiimpl.autocrafting.CraftingManager", remap = false)
public abstract class RsCraftingManagerMixin {
    @Inject(method = "getContainers", at = @At("RETURN"))
    private void folkways$workshops(CallbackInfoReturnable<List<ICraftingPatternContainer>> result) {
        ColonyCrafter.append((ICraftingManager) (Object) this, result.getReturnValue());
    }

    @Redirect(method = "updateTasks", at = @At(value = "INVOKE",
        target = "Lcom/refinedmods/refinedstorage/api/autocrafting/task/ICraftingTask;update()Z"))
    private boolean folkways$commission(ICraftingTask task) {
        try (var scope = new NetworkTask(task.getId())) {
            boolean done = task.update();
            if (done) {
                TaskCompletions.completed(task.getId());
            }
            return done;
        }
    }
}
