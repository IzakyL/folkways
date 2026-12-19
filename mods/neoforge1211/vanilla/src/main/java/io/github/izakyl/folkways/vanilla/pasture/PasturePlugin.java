package io.github.izakyl.folkways.vanilla.pasture;

import io.github.izakyl.folkways.core.extension.api.Declaring;
import io.github.izakyl.folkways.core.front.api.Registering;
import io.github.izakyl.folkways.core.world.api.HousingRooms;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.animal.Animal;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

public final class PasturePlugin {

    private PasturePlugin() {
    }

    private static void cooldown(EntityTickEvent.Post event) {
        if (event.getEntity() instanceof Animal animal
                && animal.level() instanceof ServerLevel level && animal.getAge() == 5999) {
            int tier = HousingRooms.worldTier(level, animal.blockPosition(), "pasture");
            double factor = HousingRooms.breedingFactor(tier);
            animal.setAge((int) Math.round(6000 * factor) - 1);
        }
    }

    public static void install(IEventBus modBus) {
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(BreedingPerks::born);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(PasturePlugin::cooldown);
        modBus.addListener(Declaring.class, PastureContent::declare);
        modBus.addListener(Registering.class, PastureContent::enroll);
        if (FMLEnvironment.dist.isClient()) {
            modBus.addListener((FMLClientSetupEvent event) -> event.enqueueWork(PastureScene::declare));
        }
    }
}
