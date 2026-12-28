package io.github.izakyl.folkways.vanilla.carts.mixin;

import com.jusipat.astikorcartsredux.entity.AbstractCargoCart;
import io.github.izakyl.folkways.vanilla.person.ResidentEntity;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;

/** A puller walks past the cart in its own hands: turned round on a straight line, the two would hold each other fast. */
@Mixin(ResidentEntity.class)
public abstract class PullerMixin extends PathfinderMob {
    private PullerMixin(EntityType<? extends PathfinderMob> type, Level level) {
        super(type, level);
    }

    @Override
    public boolean canCollideWith(Entity other) {
        return super.canCollideWith(other) && !(other instanceof AbstractCargoCart cart && cart.getPulling() == this);
    }
}
