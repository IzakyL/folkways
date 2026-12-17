package io.github.izakyl.folkways.core;

import io.github.izakyl.folkways.core.base.FolkwaysMixinPlugin;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class ForgeMixinPlugin extends FolkwaysMixinPlugin {
    private static final Map<String, String> REQUIRED_MODS = Map.of(
        "CuriosResidentSlotsMixin", "curios",
        "AccessoriesResidentSlotsMixin", "accessories",
        "AccessoriesHolderAccessor", "accessories",
        "DrawerControllerAccessor", "storagedrawers",
        "DrawerSlotAccessor", "storagedrawers",
        "BackpackInventoryProviderAccessor", "sophisticatedbackpacks",
        "Ae2CraftingInsertMixin", "ae2",
        "RsCraftingManagerMixin", "refinedstorage");

    @Override
    protected Map<String, String> modOnly() {
        return REQUIRED_MODS;
    }

    @Override
    protected Set<String> createOnly() {
        return Set.of();
    }

    @Override
    protected List<Degradable> degradable() {
        return List.of();
    }
}
