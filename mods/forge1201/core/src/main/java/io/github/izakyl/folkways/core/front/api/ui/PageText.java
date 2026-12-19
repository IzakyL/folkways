package io.github.izakyl.folkways.core.front.api.ui;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DynamicOps;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;

final class PageText {
    static final Codec<Component> CODEC = Codec.STRING.xmap(
        Component.Serializer::fromJson, Component.Serializer::toJson);

    private PageText() {
    }

    static DynamicOps<Tag> ops(HolderLookup.Provider registries) {
        return NbtOps.INSTANCE;
    }
}
