package io.github.izakyl.folkways.core.mixin.accessor;

import io.wispforest.accessories.api.AccessoriesContainer;
import java.util.Map;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.gen.Accessor;

@Pseudo
@Mixin(targets = "io.wispforest.accessories.impl.AccessoriesHolderImpl", remap = false)
public interface AccessoriesHolderAccessor {
    @Accessor("slotContainers")
    Map<String, AccessoriesContainer> folkways$containers();
}
