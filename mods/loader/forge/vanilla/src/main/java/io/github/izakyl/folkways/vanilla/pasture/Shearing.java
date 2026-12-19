package io.github.izakyl.folkways.vanilla.pasture;

import java.util.List;
import java.util.Optional;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraftforge.common.IForgeShearable;

final class Shearing {
    private Shearing() {
    }

    static Optional<List<ItemStack>> cut(ServerLevel level, Animal beast, ItemStack shears) {
        if (!(beast instanceof IForgeShearable shearable)
                || !shearable.isShearable(shears, level, beast.blockPosition())) {
            return Optional.empty();
        }
        int fortune = shears.getEnchantmentLevel(Enchantments.BLOCK_FORTUNE);
        return Optional.of(shearable.onSheared(null, shears, level, beast.blockPosition(), fortune));
    }
}
