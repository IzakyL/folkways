package io.github.izakyl.folkways.talk;

import io.github.izakyl.folkways.core.front.api.read.Residents;
import java.util.Comparator;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.DataPackRegistryEvent;

@EventBusSubscriber(modid = TalkMod.ID, bus = EventBusSubscriber.Bus.MOD)
public final class Personas {

    public static final ResourceKey<Registry<Persona>> REGISTRY =
        ResourceKey.createRegistryKey(ResourceLocation.fromNamespaceAndPath(TalkMod.ID, "persona"));

    private Personas() {
    }

    @SubscribeEvent
    public static void register(DataPackRegistryEvent.NewRegistry event) {
        event.dataPackRegistry(REGISTRY, Persona.CODEC);
    }

    public static Optional<TalkPacket.PersonaContext> match(RegistryAccess access, Residents.Snapshot snapshot) {
        String name = Persona.normalize(snapshot.name().getString());
        return access.registry(REGISTRY).stream().flatMap(registry -> registry.entrySet().stream())
            .filter(entry -> {
                var match = entry.getValue().match();
                return (match.look().isEmpty() || match.look().equals(snapshot.lookId()))
                    && (match.name().isEmpty() || match.name().get().equals(name));
            })
            .min(Comparator.<Map.Entry<ResourceKey<Persona>, Persona>>comparingInt(entry ->
                entry.getValue().match().specificity()).reversed()
                .thenComparing(Comparator.comparingInt((Map.Entry<ResourceKey<Persona>, Persona> entry) ->
                    entry.getValue().priority()).reversed())
                .thenComparing(entry -> entry.getKey().location().toString()))
            .map(entry -> new TalkPacket.PersonaContext(entry.getKey().location(), entry.getValue().description()));
    }
}
