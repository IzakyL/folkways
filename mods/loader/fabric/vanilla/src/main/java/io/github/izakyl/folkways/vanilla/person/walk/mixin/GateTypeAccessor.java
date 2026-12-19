package io.github.izakyl.folkways.vanilla.person.walk.mixin;

import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.state.properties.WoodType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(FenceGateBlock.class)
public interface GateTypeAccessor {
    @Accessor("type")
    WoodType folkways$woodType();
}
