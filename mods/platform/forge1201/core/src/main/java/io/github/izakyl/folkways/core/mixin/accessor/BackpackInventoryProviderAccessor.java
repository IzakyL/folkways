package io.github.izakyl.folkways.core.mixin.accessor;

import java.util.Map;
import net.p3pp3rf1y.sophisticatedbackpacks.util.PlayerInventoryHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Preserve the native registration priority instead of imposing the equipment page's display order. */
@org.spongepowered.asm.mixin.Pseudo
@Mixin(targets = "net.p3pp3rf1y.sophisticatedbackpacks.util.PlayerInventoryProvider", remap = false)
public interface BackpackInventoryProviderAccessor {
    @Accessor("playerInventoryHandlers")
    Map<String, PlayerInventoryHandler> folkways$handlers();
}
