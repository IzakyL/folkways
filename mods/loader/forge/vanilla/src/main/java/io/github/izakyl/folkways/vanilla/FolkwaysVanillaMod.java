package io.github.izakyl.folkways.vanilla;

import io.github.izakyl.folkways.core.effect.perk.PerkPool;
import io.github.izakyl.folkways.core.resident.api.PathProbes;
import io.github.izakyl.folkways.core.shell.api.OptionalIntegrations;
import io.github.izakyl.folkways.vanilla.carts.CartEvents;
import io.github.izakyl.folkways.vanilla.chiselsandbits.CandBPatterns;
import io.github.izakyl.folkways.vanilla.combat.FacilityEngagements;
import io.github.izakyl.folkways.vanilla.cookery.CookeryPlugin;
import io.github.izakyl.folkways.vanilla.create.ForgeCreate;
import io.github.izakyl.folkways.vanilla.epicfight.ResidentEpicFightIntegration;
import io.github.izakyl.folkways.vanilla.golems.GolemWork;
import io.github.izakyl.folkways.vanilla.person.ForgeImmigration;
import io.github.izakyl.folkways.vanilla.person.ResidentEntity;
import io.github.izakyl.folkways.vanilla.person.Workshops;
import io.github.izakyl.folkways.vanilla.person.walk.ResidentPathNavigation;
import io.github.izakyl.folkways.vanilla.tacz.TaczResidentIntegration;
import io.github.izakyl.folkways.vanilla.toms.TomsOrdersPlugin;
import io.github.izakyl.folkways.vanilla.upgrade.VanillaUpgrades;
import io.github.izakyl.folkways.vanilla.warfare.WarfareResidentIntegration;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.EntityAttributeCreationEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.event.config.ModConfigEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

@Mod(FolkwaysVanillaMod.ID)
public final class FolkwaysVanillaMod {
    public static final String ID = "folkways_vanilla";
    private static final DeferredRegister<EntityType<?>> TYPES =
        DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, ID);
    public static final RegistryObject<EntityType<ResidentEntity>> RESIDENT =
        TYPES.register("resident", () -> EntityType.Builder.of(ResidentEntity::new, MobCategory.MISC)
            .sized(0.6F, 1.95F)
            .clientTrackingRange(8)
            .build(ID + ":resident"));

    public FolkwaysVanillaMod(FMLJavaModLoadingContext context) {
        IEventBus bus = context.getModEventBus();
        context.registerConfig(ModConfig.Type.SERVER, FolkwaysVanillaConfig.SPEC);
        bus.addListener((ModConfigEvent.Loading event) -> regrant(event));
        bus.addListener((ModConfigEvent.Reloading event) -> regrant(event));
        VanillaUpgrades.register();
        PathProbes.install(ResidentPathNavigation::new);
        FacilityEngagements.install();
        if (OptionalIntegrations.MODULAR_GOLEMS.enabled()) {
            bus.addListener(GolemWork::relate);
        }
        if (OptionalIntegrations.CHISELS_AND_BITS.enabled()) {
            CandBPatterns.install(bus, context);
        }
        TYPES.register(bus);
        if (OptionalIntegrations.CREATE.enabled()) {
            ForgeCreate.install(bus, context);
        }
        BuiltinPlugins.install(bus);
        TomsOrdersPlugin.install(bus);
        if (OptionalIntegrations.TACZ.enabled()) {
            TaczResidentIntegration.install(bus, context);
        }
        if (OptionalIntegrations.SUPERB_WARFARE.enabled()) {
            WarfareResidentIntegration.install(bus);
        }
        if (OptionalIntegrations.COOKERY.enabled()) {
            CookeryPlugin.install(bus);
        }
        if (OptionalIntegrations.CARTS.enabled()) {
            CartEvents.install(bus);
        }
        if (OptionalIntegrations.EPIC_FIGHT.enabled()) {
            ResidentEpicFightIntegration.install(bus);
        }
        bus.addListener(this::attributes);
        MinecraftForge.EVENT_BUS.addListener(ForgeImmigration::commands);
        MinecraftForge.EVENT_BUS.addListener(ForgeImmigration::bed);
        MinecraftForge.EVENT_BUS.addListener(ForgeImmigration::tick);
        MinecraftForge.EVENT_BUS.addListener(ForgeImmigration::removed);
        Workshops.registerTargets();
        MinecraftForge.EVENT_BUS.addListener(Workshops::commands);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGHEST, Workshops::mark);
    }

    private void regrant(ModConfigEvent event) {
        if (event.getConfig().getSpec() == FolkwaysVanillaConfig.SPEC) {
            PerkPool.regrant();
        }
    }

    private void attributes(EntityAttributeCreationEvent event) {
        event.put(RESIDENT.get(), ResidentEntity.createAttributes().build());
    }
}
