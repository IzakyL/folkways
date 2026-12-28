package io.github.izakyl.folkways.vanilla.pasture;

import io.github.izakyl.folkways.core.item.api.ItemDrops;
import java.util.List;
import java.util.Optional;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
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
        var drops = ItemDrops.capture(level, beast.getBoundingBox().inflate(1), () -> {
            shearable.shear(SoundSource.NEUTRAL);
            return beast;
        });
        return Optional.of(drops.items());
    }
}
