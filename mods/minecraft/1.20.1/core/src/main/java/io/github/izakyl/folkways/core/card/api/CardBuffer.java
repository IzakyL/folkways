package io.github.izakyl.folkways.core.card.api;

import java.util.Optional;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/** Native item and component formats used by play packets. */
public final class CardBuffer {
    private CardBuffer() {
    }

    static void writeItem(FriendlyByteBuf buffer, ItemStack stack) {
        // The vanilla writer can omit tags for non-damageable items. Cards need the complete stack.
        buffer.writeBoolean(!stack.isEmpty());
        if (!stack.isEmpty()) {
            buffer.writeId(BuiltInRegistries.ITEM, stack.getItem());
            buffer.writeByte(stack.getCount());
            buffer.writeNbt(stack.getTag());
        }
    }

    static ItemStack readItem(FriendlyByteBuf buffer) {
        return buffer.readItem();
    }

    public static void writeText(FriendlyByteBuf buffer, Component text) {
        buffer.writeComponent(text);
    }

    public static Component readText(FriendlyByteBuf buffer) {
        return buffer.readComponent();
    }

    public static void writeOptionalText(FriendlyByteBuf buffer, Optional<Component> text) {
        buffer.writeOptional(text, FriendlyByteBuf::writeComponent);
    }

    public static Optional<Component> readOptionalText(FriendlyByteBuf buffer) {
        return buffer.readOptional(FriendlyByteBuf::readComponent);
    }
}
