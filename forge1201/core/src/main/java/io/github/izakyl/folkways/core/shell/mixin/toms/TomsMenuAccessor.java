package io.github.izakyl.folkways.core.shell.mixin.toms;

import com.tom.storagemod.gui.StorageTerminalMenu;
import java.util.List;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.gen.Accessor;

@Pseudo
@Mixin(value = StorageTerminalMenu.class, remap = false)
public interface TomsMenuAccessor {
    @Accessor("storageSlotList")
    List<StorageTerminalMenu.SlotStorage> folkways$slots();
}
