package io.github.izakyl.folkways.core.base.client;

import io.github.izakyl.folkways.core.front.api.Shape;
import io.github.izakyl.folkways.core.front.engine.item.ColonyBookItem;
import java.util.function.BiFunction;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

/** Modern item models select the gesture from a component. Predict it on the rendering copy only. */
public final class BookPreview {
    private static BiFunction<ItemStack, LivingEntity, Shape.Gesture> shown;

    private BookPreview() {
    }

    public static void install(BiFunction<ItemStack, LivingEntity, Shape.Gesture> gesture) {
        shown = gesture;
    }

    public static ItemStack display(ItemStack stack, LivingEntity owner) {
        if (shown == null || !stack.is(ColonyBookItem.item())) {
            return stack;
        }
        var gesture = shown.apply(stack, owner);
        if (gesture == ColonyBookItem.gesture(stack)) {
            return stack;
        }
        var copy = stack.copy();
        ColonyBookItem.setGesture(copy, gesture);
        return copy;
    }
}
