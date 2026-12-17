package io.github.izakyl.folkways.vanilla;

import io.github.izakyl.folkways.vanilla.person.Immigration;
import io.github.izakyl.folkways.vanilla.person.ResidentEntity;
import io.github.izakyl.folkways.vanilla.person.Workshops;
import io.github.izakyl.folkways.vanilla.supply.SupplyContent;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.EntityAttributeCreationEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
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
        TYPES.register("resident", () -> EntityType.Builder.of(ResidentEntity::new, MobCategory.CREATURE)
            .sized(0.6F, 1.8F)
            .build(ID + ":resident"));

    public FolkwaysVanillaMod(FMLJavaModLoadingContext context) {
        IEventBus bus = context.getModEventBus();
        context.registerConfig(ModConfig.Type.SERVER, FolkwaysVanillaConfig.SPEC);
        TYPES.register(bus);
        SupplyContent.install(bus);
        bus.addListener(this::attributes);
        MinecraftForge.EVENT_BUS.addListener(Immigration::commands);
        MinecraftForge.EVENT_BUS.addListener(Immigration::bed);
        MinecraftForge.EVENT_BUS.addListener(Workshops::commands);
        MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGHEST, Workshops::mark);
    }

    private void attributes(EntityAttributeCreationEvent event) {
        event.put(RESIDENT.get(), ResidentEntity.createAttributes().build());
    }
}
