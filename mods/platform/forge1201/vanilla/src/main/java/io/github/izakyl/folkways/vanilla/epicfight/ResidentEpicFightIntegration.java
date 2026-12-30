package io.github.izakyl.folkways.vanilla.epicfight;

import io.github.izakyl.folkways.vanilla.epicfight.client.EpicFightClient;
import io.github.izakyl.folkways.vanilla.person.PersonBody;
import io.github.izakyl.folkways.vanilla.person.ResidentEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.entity.EntityAttributeModificationEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.fml.loading.FMLEnvironment;
import yesman.epicfight.api.forgeevent.EntityPatchRegistryEvent;
import yesman.epicfight.gameasset.Armatures;
import yesman.epicfight.world.entity.ai.attribute.EpicFightAttributes;

/** Optional combat renderer and weapon implementation for Folkways' human residents. */
public final class ResidentEpicFightIntegration {
    private ResidentEpicFightIntegration() {
    }

    public static void install(IEventBus modBus) {
        modBus.addListener((EntityPatchRegistryEvent event) -> {
            Armatures.registerEntityTypeArmature(PersonBody.RESIDENT.get(), Armatures.BIPED);
            event.getTypeEntry().put(PersonBody.RESIDENT.get(),
                entity -> () -> new ResidentEpicFightPatch((ResidentEntity) entity));
        });
        modBus.addListener(ResidentEpicFightIntegration::attributes);
        modBus.addListener((FMLCommonSetupEvent event) -> event.enqueueWork(ResidentEpicFightPatch::setup));
        if (FMLEnvironment.dist == Dist.CLIENT) {
            EpicFightClient.install(modBus);
        }
    }

    private static void attributes(EntityAttributeModificationEvent event) {
        // Resident is MISC, so do not depend on EF discovering it in the vanilla humanoid list.
        add(event, Attributes.ATTACK_SPEED);
        add(event, EpicFightAttributes.WEIGHT.get());
        add(event, EpicFightAttributes.IMPACT.get());
        add(event, EpicFightAttributes.ARMOR_NEGATION.get());
        add(event, EpicFightAttributes.MAX_STRIKES.get());
        add(event, EpicFightAttributes.STUN_ARMOR.get());
        add(event, EpicFightAttributes.EXECUTION_RESISTANCE.get());
        add(event, EpicFightAttributes.OFFHAND_ATTACK_SPEED.get());
        add(event, EpicFightAttributes.OFFHAND_MAX_STRIKES.get());
        add(event, EpicFightAttributes.OFFHAND_ARMOR_NEGATION.get());
        add(event, EpicFightAttributes.OFFHAND_IMPACT.get());
    }

    private static void add(EntityAttributeModificationEvent event, Attribute attribute) {
        if (!event.has(PersonBody.RESIDENT.get(), attribute)) {
            event.add(PersonBody.RESIDENT.get(), attribute);
        }
    }
}
