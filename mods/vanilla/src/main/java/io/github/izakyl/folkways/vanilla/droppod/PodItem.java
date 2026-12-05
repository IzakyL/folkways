package io.github.izakyl.folkways.vanilla.droppod;

import io.github.izakyl.folkways.vanilla.droppod.liberate.LiberatePayload;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;

final class PodItem extends BlockItem {
    PodItem(PodBlock block, Properties properties) {
        super(block, properties);
    }

    @Override
    public Component getName(ItemStack stack) {
        String payload = stack.getOrDefault(DropPodContent.PAYLOAD.get(), "");
        return payload.isEmpty() ? super.getName(stack)
            : Component.translatable("folkways.drop_pod.named", super.getName(stack), LiberatePayload.name(payload));
    }
}
