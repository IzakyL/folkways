package io.github.izakyl.folkways.vanilla.person.mixin;

import net.minecraft.world.entity.EntityReference;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(AbstractHorse.class)
public interface HorseOwnerAccessor {
    // setOwner requires a loaded entity. A foal also inherits an offline owner's reference.
    @Accessor("owner")
    void folkways$setOwnerReference(EntityReference<LivingEntity> owner);
}
