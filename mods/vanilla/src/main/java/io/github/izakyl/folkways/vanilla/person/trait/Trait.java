package io.github.izakyl.folkways.vanilla.person.trait;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.effect.Modifier;
import io.github.izakyl.folkways.core.effect.Scope;
import io.github.izakyl.folkways.core.effect.Stats;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;

public record Trait(String translation, List<Change> modifiers, Map<String, Double> weights,
                    List<ResourceLocation> excludes, Map<ResourceLocation, Double> compatibility) {

    public net.minecraft.network.chat.MutableComponent label() {
        var detail = net.minecraft.network.chat.Component.empty();
        modifiers.forEach(change -> {
            if (!detail.getSiblings().isEmpty()) {
                detail.append("\n");
            }
            detail.append(net.minecraft.network.chat.Component.translatableWithFallback(
                "folkways.trait.modifier." + change.op(), "%s " + change.op() + " %s",
                net.minecraft.network.chat.Component.translatableWithFallback(
                    "folkways.trait.stat." + PlatformIds.parse(change.stat()).getPath(), change.stat()),
                change.value()));
            change.trade().ifPresent(id -> detail.append(" (" + id + ")"));
            change.activity().ifPresent(id -> detail.append(" (" + id + ")"));
        });
        weights.entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(entry -> {
            if (!detail.getSiblings().isEmpty()) {
                detail.append("\n");
            }
            detail.append(net.minecraft.network.chat.Component.translatableWithFallback(
                "folkways.trait.weight." + entry.getKey(), entry.getKey() + ": %s", entry.getValue()));
        });
        return net.minecraft.network.chat.Component.translatable(translation).withStyle(style -> style.withHoverEvent(
            new net.minecraft.network.chat.HoverEvent(net.minecraft.network.chat.HoverEvent.Action.SHOW_TEXT, detail)));
    }

    public record Change(String op, String stat, double value, Optional<ResourceLocation> trade,
                         Optional<ResourceLocation> activity) {
        static final Codec<Change> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.fieldOf("op").forGetter(Change::op),
            Codec.STRING.fieldOf("stat").forGetter(Change::stat),
            Codec.DOUBLE.optionalFieldOf("value", 0.0).forGetter(Change::value),
            ResourceLocation.CODEC.optionalFieldOf("trade").forGetter(Change::trade),
            ResourceLocation.CODEC.optionalFieldOf("activity").forGetter(Change::activity)
        ).apply(i, Change::new));

        public Modifier modifier() {
            Scope scope = new Scope(trade, activity);
            if (op.equals("grant") || op.equals("forbid")) {
                var flag = new io.github.izakyl.folkways.core.effect.Flag(PlatformIds.parse(stat));
                return op.equals("grant") ? new Modifier.Grant(flag, scope) : new Modifier.Forbid(flag, scope);
            }
            var target = Stats.EXPLAINED.stream().filter(s -> s.id().toString().equals(stat)).findFirst().orElseThrow();
            return switch (op) {
                case "add" -> new Modifier.Add(target, value, scope);
                case "multiply" -> new Modifier.Multiply(target, value, scope);
                default -> throw new IllegalArgumentException(op);
            };
        }
    }

    public static final Codec<Trait> CODEC = RecordCodecBuilder.create(i -> i.group(
        Codec.STRING.fieldOf("translation").forGetter(Trait::translation),
        Change.CODEC.listOf().optionalFieldOf("modifiers", List.of()).forGetter(Trait::modifiers),
        Codec.unboundedMap(Codec.STRING, Codec.DOUBLE).optionalFieldOf("weights", Map.of()).forGetter(Trait::weights),
        ResourceLocation.CODEC.listOf().optionalFieldOf("excludes", List.of()).forGetter(Trait::excludes),
        Codec.unboundedMap(ResourceLocation.CODEC, Codec.DOUBLE).optionalFieldOf("compatibility", Map.of())
            .forGetter(Trait::compatibility)
    ).apply(i, Trait::new));
}
