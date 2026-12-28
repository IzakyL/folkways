package io.github.izakyl.folkways.core.inventory.internal;

import com.google.gson.JsonParseException;
import java.util.Optional;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;

final class VerdictReasons {

    private VerdictReasons() {
    }

    static Tag save(MinecraftServer server, Component reason) {
        return StringTag.valueOf(Component.Serializer.toJson(reason));
    }

    static Optional<Component> load(MinecraftServer server, Tag tag) {
        if (!(tag instanceof StringTag text)) {
            return Optional.empty();
        }
        try {
            return Optional.ofNullable(Component.Serializer.fromJson(text.getAsString()));
        } catch (JsonParseException malformed) {
            return Optional.empty();
        }
    }
}
