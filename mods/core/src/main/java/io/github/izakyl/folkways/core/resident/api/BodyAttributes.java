package io.github.izakyl.folkways.core.resident.api;

import io.github.izakyl.folkways.core.effect.Effects;
import io.github.izakyl.folkways.core.effect.Stats;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;

final class BodyAttributes {
    private static final ResourceLocation SPEED_MODIFIER =
        ResourceLocation.fromNamespaceAndPath("folkways_core", "effect_speed");
    private static final ResourceLocation REACH_MODIFIER =
        ResourceLocation.fromNamespaceAndPath("folkways_core", "effect_reach");

    private BodyAttributes() {
    }

    static void carry(Body body, Effects effects) {
        modify(body, Attributes.BLOCK_INTERACTION_RANGE, REACH_MODIFIER, effects.value(Stats.REACH),
            AttributeModifier.Operation.ADD_VALUE);
        modify(body, Attributes.MOVEMENT_SPEED, SPEED_MODIFIER, effects.value(Stats.MOVE_SPEED) - 1.0,
            AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
    }

    // Takes off what effects put on the body's attributes. The pack keeps its cells, and what is in them.
    static void shed(Body body) {
        modify(body, Attributes.BLOCK_INTERACTION_RANGE, REACH_MODIFIER, 0.0, AttributeModifier.Operation.ADD_VALUE);
        modify(body, Attributes.MOVEMENT_SPEED, SPEED_MODIFIER, 0.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
    }

    private static void modify(Body body, Holder<Attribute> attribute, ResourceLocation id, double amount,
                               AttributeModifier.Operation operation) {
        AttributeInstance instance = body.mob().getAttribute(attribute);
        if (instance == null) {
            return;
        }
        instance.removeModifier(id);
        if (amount != 0.0) {
            instance.addTransientModifier(new AttributeModifier(id, amount, operation));
        }
    }
}
