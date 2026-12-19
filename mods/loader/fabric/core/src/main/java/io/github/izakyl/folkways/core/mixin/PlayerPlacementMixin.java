package io.github.izakyl.folkways.core.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import io.github.izakyl.folkways.core.world.api.ChangeEvents;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(BlockItem.class)
abstract class PlayerPlacementMixin {
    @WrapMethod(method = "place")
    private InteractionResult folkways$place(BlockPlaceContext context, Operation<InteractionResult> original) {
        return ChangeEvents.place(context, () -> original.call(context));
    }
}
