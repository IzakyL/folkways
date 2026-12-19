package io.github.izakyl.folkways.vanilla.pasture;

import io.github.izakyl.folkways.core.extension.api.Declaring;
import io.github.izakyl.folkways.core.front.api.Registering;
import io.github.izakyl.folkways.core.world.api.HousingRooms;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.loading.FMLEnvironment;

public final class PasturePlugin {

    private PasturePlugin() {
    }

    public static void cooldown(Entity entity) {
        if (entity instanceof Animal animal
                && animal.level() instanceof ServerLevel level && animal.getAge() == 5999) {
            int tier = HousingRooms.worldTier(level, animal.blockPosition(), "pasture");
            double factor = HousingRooms.breedingFactor(tier);
            animal.setAge((int) Math.round(6000 * factor) - 1);
        }
    }

    public static void install(IEventBus modBus) {
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.addListener(BreedingPerks::born);

        modBus.addListener(PastureContent::declare);
        modBus.addListener(PastureContent::enroll);
        if (FMLEnvironment.dist.isClient()) {
            modBus.addListener(PastureScene::declare);
        }
    }
}
