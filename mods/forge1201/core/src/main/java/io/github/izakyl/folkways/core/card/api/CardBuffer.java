package io.github.izakyl.folkways.core.card.api;

import java.util.Optional;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/** Native item and component formats used by play packets. */
public final class CardBuffer {
    private CardBuffer() {
    }

    static void writeItem(FriendlyByteBuf buffer, ItemStack stack) {
        buffer.writeItemStack(stack, false);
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
