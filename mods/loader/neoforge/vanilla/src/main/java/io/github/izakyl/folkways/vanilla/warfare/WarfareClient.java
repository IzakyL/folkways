package io.github.izakyl.folkways.vanilla.warfare;

import io.github.izakyl.folkways.vanilla.person.ResidentEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;

final class WarfareClient {

    private WarfareClient() {
    }

    static HumanoidModel.ArmPose pose(ResidentEntity body, ItemStack stack) {
        return IClientItemExtensions.of(stack).getArmPose(body, InteractionHand.MAIN_HAND, stack);
    }

    static float partialTick() {
        return Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false);
    }
}
