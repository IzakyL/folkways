package io.github.izakyl.folkways.talk;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import java.util.Set;
import java.util.function.Function;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

final class TalkPlatform {
    private TalkPlatform() {
    }

    static <T> Codec<T> validate(Codec<T> codec, Function<T, DataResult<T>> check) {
        return codec.flatXmap(check, check);
    }

    static void addViewers(Set<ServerPlayer> viewers, ServerLevel level, Entity entity) {
        viewers.addAll(PlayerLookup.tracking(entity));
    }
}
