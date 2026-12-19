package io.github.izakyl.folkways.core.card.api;

import java.util.Optional;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.world.item.ItemStack;

/** Native item and component formats used by play packets. */
public final class CardBuffer {
    private CardBuffer() {
    }

    static void writeItem(FriendlyByteBuf buffer, ItemStack stack) {
        ItemStack.OPTIONAL_STREAM_CODEC.encode((RegistryFriendlyByteBuf) buffer, stack);
    }

    static ItemStack readItem(FriendlyByteBuf buffer) {
        return ItemStack.OPTIONAL_STREAM_CODEC.decode((RegistryFriendlyByteBuf) buffer);
    }

    public static void writeText(FriendlyByteBuf buffer, Component text) {
        ComponentSerialization.STREAM_CODEC.encode((RegistryFriendlyByteBuf) buffer, text);
    }

    public static Component readText(FriendlyByteBuf buffer) {
        return ComponentSerialization.STREAM_CODEC.decode((RegistryFriendlyByteBuf) buffer);
    }

    public static void writeOptionalText(FriendlyByteBuf buffer, Optional<Component> text) {
        ComponentSerialization.OPTIONAL_STREAM_CODEC.encode((RegistryFriendlyByteBuf) buffer, text);
    }

    public static Optional<Component> readOptionalText(FriendlyByteBuf buffer) {
        return ComponentSerialization.OPTIONAL_STREAM_CODEC.decode((RegistryFriendlyByteBuf) buffer);
    }
}
