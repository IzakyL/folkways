package io.github.izakyl.folkways.vanilla.person.trait;

import io.github.izakyl.folkways.core.effect.Effects;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.registries.DataPackRegistryEvent;

public final class Traits {
    public static final ResourceKey<Registry<Trait>> REGISTRY =
        ResourceKey.createRegistryKey(ResourceLocation.fromNamespaceAndPath("folkways", "trait"));

    private Traits() {
    }

    public static void register(DataPackRegistryEvent.NewRegistry event) {
        event.dataPackRegistry(REGISTRY, Trait.CODEC, Trait.CODEC);
    }

    public static List<ResourceLocation> draw(RegistryAccess access, UUID id) {
        var registry = access.registry(REGISTRY).orElseThrow();
        var candidates = new ArrayList<>(registry.keySet().stream().sorted().toList());
        Collections.shuffle(candidates, new Random(id.getMostSignificantBits() ^ id.getLeastSignificantBits()));
        return candidates.stream().flatMap(a -> candidates.stream()
            .filter(b -> !a.equals(b)
                && !registry.get(a).excludes().contains(b) && !registry.get(b).excludes().contains(a))
            .map(b -> List.of(a, b))).findFirst().orElse(List.of());
    }

    public static List<Trait> definitions(RegistryAccess access, List<ResourceLocation> ids) {
        return access.registry(REGISTRY).map(registry -> ids.stream()
            .flatMap(id -> registry.getOptional(id).stream()).toList()).orElse(List.of());
    }

    public static List<net.minecraft.network.chat.Component> labels(RegistryAccess access, List<ResourceLocation> ids) {
        return access.registry(REGISTRY).stream().flatMap(registry -> ids.stream().map(id -> {
            var trait = registry.get(id);
            if (trait == null) {
                return net.minecraft.network.chat.Component.literal(id.toString());
            }
            return trait.label();
        })).map(net.minecraft.network.chat.Component.class::cast).toList();
    }

    // A symmetric, unsaved affinity: a pair hash plus each unordered data-pack trait pairing once.
    public static double compatibility(RegistryAccess access, UUID first, List<ResourceLocation> firstTraits,
                                       UUID second, List<ResourceLocation> secondTraits) {
        UUID low = first.compareTo(second) <= 0 ? first : second;
        UUID high = first.compareTo(second) <= 0 ? second : first;
        double baseline = new Random(low.getMostSignificantBits() ^ Long.rotateLeft(low.getLeastSignificantBits(), 13)
            ^ Long.rotateLeft(high.getMostSignificantBits(), 29) ^ high.getLeastSignificantBits()).nextInt(21) - 10;
        var registry = access.registry(REGISTRY).orElseThrow();
        for (ResourceLocation a : firstTraits) {
            for (ResourceLocation b : secondTraits) {
                var left = registry.get(a);
                var right = registry.get(b);
                if (left != null && right != null) {
                    var primary = a.compareTo(b) <= 0 ? left : right;
                    var secondary = a.compareTo(b) <= 0 ? right : left;
                    var target = a.compareTo(b) <= 0 ? b : a;
                    var reverse = a.compareTo(b) <= 0 ? a : b;
                    baseline += primary.compatibility().getOrDefault(target,
                        secondary.compatibility().getOrDefault(reverse, 0.0));
                }
            }
        }
        return baseline;
    }

    public static Effects effects(RegistryAccess access, List<ResourceLocation> ids) {
        return Effects.of(access.registry(REGISTRY).stream().flatMap(registry -> ids.stream()
            .flatMap(id -> registry.getOptional(id).stream()
                .flatMap(trait -> trait.modifiers().stream()
                    .map(change -> new Effects.Part("trait/" + id, change.modifier()))))).toList());
    }
}
