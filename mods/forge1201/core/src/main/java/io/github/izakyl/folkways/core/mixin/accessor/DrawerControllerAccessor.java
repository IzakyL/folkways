package io.github.izakyl.folkways.core.mixin.accessor;

import java.util.List;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@org.spongepowered.asm.mixin.Pseudo
@Mixin(targets = "com.jaquadro.minecraft.storagedrawers.block.tile.BlockEntityController", remap = false)
public interface DrawerControllerAccessor {

    @Accessor("drawerSlotList")
    List<?> folkways$drawerSlots();
}
