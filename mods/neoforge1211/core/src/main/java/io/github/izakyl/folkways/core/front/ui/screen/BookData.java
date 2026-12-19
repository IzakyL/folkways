package io.github.izakyl.folkways.core.front.ui.screen;

import io.netty.buffer.ByteBuf;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.item.ItemStack;

final class BookData {
    private BookData() {
    }

    static RegistryFriendlyByteBuf buffer(ByteBuf data, RegistryAccess access) {
        return new RegistryFriendlyByteBuf(data, access);
    }

    static Tag save(ItemStack stack, RegistryAccess access) {
        return stack.save(access);
    }

    static ItemStack read(CompoundTag tag, RegistryAccess access) {
        return ItemStack.parseOptional(access, tag);
    }
}
