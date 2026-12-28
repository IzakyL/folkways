package io.github.izakyl.folkways.core;

import io.github.izakyl.folkways.core.base.FolkwaysMixinPlugin;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class ForgeMixinPlugin extends FolkwaysMixinPlugin {
    private static final Map<String, String> REQUIRED_MODS = Map.ofEntries(
        Map.entry("CuriosResidentSlotsMixin", "curios"),
        Map.entry("AccessoriesResidentSlotsMixin", "accessories"),
        Map.entry("AccessoriesHolderAccessor", "accessories"),
        Map.entry("DrawerControllerAccessor", "storagedrawers"),
        Map.entry("DrawerSlotAccessor", "storagedrawers"),
        Map.entry("BackpackInventoryProviderAccessor", "sophisticatedbackpacks"),
        Map.entry("Ae2CraftingInsertMixin", "ae2"),
        Map.entry("Ae2CommissionMixin", "ae2"),
        Map.entry("Ae2TerminalMenuMixin", "ae2"),
        Map.entry("Ae2TerminalScreenMixin", "ae2"),
        Map.entry("RsCraftingManagerMixin", "refinedstorage"));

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
