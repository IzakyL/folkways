package io.github.izakyl.folkways.vanilla;

import io.github.izakyl.folkways.vanilla.damagecontrol.DamageControlScene;
import io.github.izakyl.folkways.vanilla.farming.FarmingScene;
import io.github.izakyl.folkways.vanilla.fishing.FishingScene;
import io.github.izakyl.folkways.vanilla.groundwork.GroundworkScene;
import io.github.izakyl.folkways.vanilla.orders.OrdersScene;
import io.github.izakyl.folkways.vanilla.pasture.PastureScene;
import io.github.izakyl.folkways.vanilla.person.ResidentsScene;
import io.github.izakyl.folkways.vanilla.person.living.HouseholdScene;
import io.github.izakyl.folkways.vanilla.wares.WorkshopScene;
import net.fabricmc.api.ClientModInitializer;

public final class VanillaLessons implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        ResidentsScene.declare();
        HouseholdScene.declare();
        FarmingScene.declare();
        FishingScene.declare();
        PastureScene.declare();
        WorkshopScene.declare();
        GroundworkScene.declare();
        OrdersScene.declare();
        DamageControlScene.declare();
    }
}
