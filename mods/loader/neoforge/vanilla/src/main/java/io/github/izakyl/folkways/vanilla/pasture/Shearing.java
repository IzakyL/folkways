package io.github.izakyl.folkways.vanilla.pasture;

import java.util.List;
import java.util.Optional;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Shearable;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.item.ItemStack;

final class Shearing {
    private Shearing() {
    }

    static Optional<List<ItemStack>> cut(ServerLevel level, Animal beast, ItemStack shears) {
        if (!(beast instanceof Shearable shearable) || !shearable.readyForShearing()) {
            return Optional.empty();
        }
        return Optional.of(shearable.onSheared(null, shears, level, beast.blockPosition()));
    }
}
