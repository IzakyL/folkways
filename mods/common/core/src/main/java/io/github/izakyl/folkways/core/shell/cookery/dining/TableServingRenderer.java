package io.github.izakyl.folkways.core.shell.cookery.dining;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import io.github.izakyl.folkways.core.shell.cookery.api.KitchenBindings;
import java.util.function.IntFunction;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.core.NonNullList;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.Level;

public final class TableServingRenderer {
    private TableServingRenderer() {
    }

    // The native renderer counts occupied slots, then draws only slots [0, count).
    // Return a compact view only if eating left a hole before a remaining serving.
    public static NonNullList<ItemStack> compact(int slots, IntFunction<ItemStack> stackAt) {
        int next = 0;
        NonNullList<ItemStack> visible = null;
        for (int slot = 0; slot < slots; slot++) {
            ItemStack stack = stackAt.apply(slot);
            if (stack.isEmpty()) continue;
            if (visible == null && slot != next) {
                visible = NonNullList.withSize(slots, ItemStack.EMPTY);
                for (int i = 0; i < next; i++) visible.set(i, stackAt.apply(i));
            }
            if (visible != null) visible.set(next, stack);
            next++;
        }
        return visible;
    }

    public static void render(ItemRenderer renderer, ItemStack stack, ItemDisplayContext context,
                              int light, int overlay, PoseStack pose, MultiBufferSource buffers,
                              Level level, int seed) {
        var dish = TableFoodModels.placedDish(stack);
        if (dish == null) {
            if (!KitchenBindings.food(stack) || stack.getItem() instanceof BlockItem
                    || stack.getUseAnimation() == UseAnim.DRINK) {
                renderer.renderStatic(stack, context, light, overlay, pose, buffers, level, seed);
                return;
            }
            // Most Cookery recipes only supply a generated inventory icon. The native FIXED
            // presentation stands those upright like item frames. Lay them on the tabletop.
            pose.pushPose();
            pose.translate(0, -0.47, 0);
            pose.mulPose(Axis.XP.rotationDegrees(90));
            renderer.renderStatic(stack, ItemDisplayContext.NONE, light, overlay, pose, buffers, level, seed);
            pose.popPose();
            return;
        }
        var model = Minecraft.getInstance().getBlockRenderer().getBlockModel(dish);
        // Use Cookery's placed geometry: its item model can be only a generated inventory icon.
        // The native table already scales every serving to 0.65; do not halve it again.
        // ItemRenderer centers block geometry around -0.5. Compensate for the extra 0.25
        // downward extent versus the old half-size model so its base stays on the tabletop.
        pose.pushPose();
        pose.translate(0, 0.25, 0);
        renderer.render(stack, ItemDisplayContext.NONE, false, pose, buffers, light, overlay, model);
        pose.popPose();
    }
}
