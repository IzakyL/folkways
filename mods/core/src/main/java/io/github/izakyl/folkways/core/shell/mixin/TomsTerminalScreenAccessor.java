package io.github.izakyl.folkways.core.shell.mixin;

import com.tom.storagemod.screen.AbstractStorageTerminalScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

// Lets an extension's entries into the terminal's client item list be filtered and sorted on the next tick.
@Mixin(value = AbstractStorageTerminalScreen.class, remap = false)
public interface TomsTerminalScreenAccessor {

    @Accessor("refreshItemList")
    void folkways$refreshItemList(boolean refresh);
}
