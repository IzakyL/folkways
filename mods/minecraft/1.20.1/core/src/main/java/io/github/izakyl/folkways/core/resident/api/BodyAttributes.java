package io.github.izakyl.folkways.core.resident.api;

import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.effect.Effects;
import io.github.izakyl.folkways.core.effect.Stats;
import java.util.UUID;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;

final class BodyAttributes {
    private static final UUID SPEED_MODIFIER =
        UUID.fromString("a7ae6631-77c4-46d4-aec1-d0ad4556aa10");
    private static final UUID REACH_MODIFIER =
        UUID.fromString("93241d59-c94f-41ff-bd0a-3a74688a669b");

    private BodyAttributes() {
    }

    static void carry(Body body, Effects effects) {
        reach(body, effects.value(Stats.REACH));
        modify(body, Attributes.MOVEMENT_SPEED, SPEED_MODIFIER, effects.value(Stats.MOVE_SPEED) - 1.0,
            AttributeModifier.Operation.MULTIPLY_TOTAL);
    }

    // Takes off what effects put on the body's attributes. The pack keeps its cells, and what is in them.
    static void shed(Body body) {
        reach(body, 0.0);
        modify(body, Attributes.MOVEMENT_SPEED, SPEED_MODIFIER, 0.0, AttributeModifier.Operation.MULTIPLY_TOTAL);
    }

    // 1.20.1 has no vanilla reach attribute. Only modify an attribute supplied by the loader or a reach mod.
    private static void reach(Body body, double amount) {
        BuiltInRegistries.ATTRIBUTE.getOptional(PlatformIds.of("forge", "block_reach"))
            .or(() -> BuiltInRegistries.ATTRIBUTE.getOptional(PlatformIds.of("reach-entity-attributes", "reach")))
            .ifPresent(attribute -> modify(body, attribute, REACH_MODIFIER, amount, AttributeModifier.Operation.ADDITION));
    }

    private static void modify(Body body, Attribute attribute, UUID id, double amount,
                               AttributeModifier.Operation operation) {
        AttributeInstance instance = body.mob().getAttribute(attribute);
        if (instance == null) {
            return;
        }
        instance.removeModifier(id);
        if (amount != 0.0) {
            instance.addTransientModifier(new AttributeModifier(id, "Folkways resident effect", amount, operation));
        }
    }
}
