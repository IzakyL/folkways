package io.github.izakyl.folkways.vanilla.droppod;

import io.github.izakyl.folkways.vanilla.droppod.liberate.LiberatePayload;
import net.minecraft.core.HolderLookup;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CustomRecipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.level.Level;

final class PodLoadingRecipe extends CustomRecipe {
    PodLoadingRecipe(CraftingBookCategory category) {
        super(category);
    }

    private static ItemStack load(CraftingInput input) {
        ItemStack pod = ItemStack.EMPTY;
        ItemStack card = ItemStack.EMPTY;
        for (int i = 0; i < input.size(); i++) {
            ItemStack stack = input.getItem(i);
            if (stack.isEmpty()) continue;
            if (stack.getItem() instanceof PodItem) {
                if (!pod.isEmpty() || stack.has(DropPodContent.PAYLOAD.get())) return ItemStack.EMPTY;
                pod = stack;
            } else {
                if (!card.isEmpty()) return ItemStack.EMPTY;
                card = stack;
            }
        }
        if (pod.isEmpty() || card.isEmpty()) return ItemStack.EMPTY;
        PodBlock.Kind kind = ((PodBlock) ((PodItem) pod.getItem()).getBlock()).kind();
        String payload = LiberatePayload.matching(card, kind);
        return payload.isEmpty() ? ItemStack.EMPTY : DropPodContent.stack(kind, payload);
    }

    @Override
    public boolean matches(CraftingInput input, Level level) {
        return !load(input).isEmpty();
    }

    @Override
    public ItemStack assemble(CraftingInput input, HolderLookup.Provider registries) {
        return load(input);
    }

    @Override
    public boolean canCraftInDimensions(int width, int height) {
        return width * height >= 2;
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return DropPodContent.LOADING.get();
    }
}
