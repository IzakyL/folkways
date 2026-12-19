package io.github.izakyl.folkways.talk;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import java.util.Set;
import java.util.function.Function;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.registries.DataPackRegistryEvent;

@EventBusSubscriber(modid = TalkMod.ID, bus = EventBusSubscriber.Bus.MOD)
public final class TalkPlatform {
    private TalkPlatform() {
    }

    @SubscribeEvent
    public static void personas(DataPackRegistryEvent.NewRegistry event) {
        event.dataPackRegistry(Personas.REGISTRY, Persona.CODEC);
    }

    @SubscribeEvent
    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("5").playToClient(TalkPacket.TYPE, TalkPacket.CODEC,
            (packet, context) -> context.enqueueWork(() -> TalkNetwork.receive(packet)));
    }

    static <T> Codec<T> validate(Codec<T> codec, Function<T, DataResult<T>> check) {
        return codec.validate(check);
    }

    static void addViewers(Set<ServerPlayer> viewers, ServerLevel level, Entity entity) {
        viewers.addAll(level.getChunkSource().chunkMap.getPlayersWatching(entity));
    }
}
