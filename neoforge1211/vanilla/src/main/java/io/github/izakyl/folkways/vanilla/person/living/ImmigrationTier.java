package io.github.izakyl.folkways.vanilla.person.living;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.Optional;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.registries.DataPackRegistryEvent;

// Extra requirements at the current population; all applicable tiers remain in force.
public record ImmigrationTier(int population, Optional<Double> averageBedroomGrade, Optional<Double> averageMood,
                              Optional<Double> averageBedSafety,
                              Optional<Double> averageBedroomComfort) {

    public static final ResourceKey<Registry<ImmigrationTier>> REGISTRY =
        ResourceKey.createRegistryKey(ResourceLocation.fromNamespaceAndPath("folkways", "immigration"));

    public static final Codec<ImmigrationTier> CODEC = RecordCodecBuilder.create(instance -> instance.group(
        Codec.intRange(0, Integer.MAX_VALUE).fieldOf("population").forGetter(ImmigrationTier::population),
        Codec.doubleRange(0, 4).optionalFieldOf("average_bedroom_grade").forGetter(ImmigrationTier::averageBedroomGrade),
        Codec.doubleRange(0, 100).optionalFieldOf("average_mood").forGetter(ImmigrationTier::averageMood),
        Codec.doubleRange(0, 4).optionalFieldOf("average_bed_safety").forGetter(ImmigrationTier::averageBedSafety),
        Codec.doubleRange(-4, 4).optionalFieldOf("average_bedroom_comfort").forGetter(ImmigrationTier::averageBedroomComfort)
    ).apply(instance, ImmigrationTier::new));

    public static void register(DataPackRegistryEvent.NewRegistry event) {
        event.dataPackRegistry(REGISTRY, CODEC, CODEC);
    }

    public static ImmigrationTier at(RegistryAccess access, int population) {
        return access.registryOrThrow(REGISTRY).stream().filter(tier -> tier.population <= population)
            .reduce(new ImmigrationTier(0, Optional.empty(), Optional.empty(), Optional.empty(),
                Optional.empty()), ImmigrationTier::merge);
    }

    private ImmigrationTier merge(ImmigrationTier other) {
        return new ImmigrationTier(Math.max(population, other.population), max(averageBedroomGrade, other.averageBedroomGrade),
            max(averageMood, other.averageMood), max(averageBedSafety, other.averageBedSafety),
            max(averageBedroomComfort, other.averageBedroomComfort));
    }

    private static Optional<Double> max(Optional<Double> first, Optional<Double> second) {
        return first.flatMap(a -> second.map(b -> Math.max(a, b))).or(() -> first).or(() -> second);
    }
}
