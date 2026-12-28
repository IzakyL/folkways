package io.github.izakyl.folkways.core.inventory.internal;

import java.util.Optional;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.server.MinecraftServer;

final class VerdictReasons {

    private VerdictReasons() {
    }

    static Tag save(MinecraftServer server, Component reason) {
        return ComponentSerialization.CODEC.encodeStart(
            server.registryAccess().createSerializationContext(NbtOps.INSTANCE), reason).getOrThrow();
    }

    static Optional<Component> load(MinecraftServer server, Tag tag) {
        return ComponentSerialization.CODEC.parse(
            server.registryAccess().createSerializationContext(NbtOps.INSTANCE), tag).result();
    }
}
