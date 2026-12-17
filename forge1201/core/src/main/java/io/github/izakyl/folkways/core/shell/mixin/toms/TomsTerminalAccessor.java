package io.github.izakyl.folkways.core.shell.mixin.toms;

import com.tom.storagemod.tile.StorageTerminalBlockEntity;
import net.minecraftforge.items.IItemHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.gen.Accessor;

@Pseudo
@Mixin(value = StorageTerminalBlockEntity.class, remap = false)
public interface TomsTerminalAccessor {
    @Accessor("itemHandler")
    IItemHandler folkways$handler();
}
