package io.github.izakyl.folkways.core.shell.toms;

import com.tom.storagemod.screen.AbstractStorageTerminalScreen;
import io.github.izakyl.folkways.core.shell.mixin.TomsTerminalScreenAccessor;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/** The client side of a Tom's terminal that extensions add to. */
@OnlyIn(Dist.CLIENT)
public final class TomsTerminalScreens {

    private TomsTerminalScreens() {
    }

    /** Has the terminal filter and sort its client item list again on its next tick, after entries were added. */
    public static void relist(AbstractStorageTerminalScreen<?> screen) {
        ((TomsTerminalScreenAccessor) screen).folkways$refreshItemList(true);
    }
}
