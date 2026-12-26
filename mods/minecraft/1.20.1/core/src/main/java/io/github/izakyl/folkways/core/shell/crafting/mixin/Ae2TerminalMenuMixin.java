package io.github.izakyl.folkways.core.shell.crafting.mixin;

import appeng.api.networking.IGridNode;
import appeng.api.stacks.AEKey;
import appeng.menu.me.common.MEStorageMenu;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import io.github.izakyl.folkways.core.shell.ae2.TerminalRecipes;
import java.util.Set;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = MEStorageMenu.class, remap = false)
public abstract class Ae2TerminalMenuMixin {

    // AE2 15 resolves wireless terminals through the host when the menu has no network node.
    // Capture the resolved node at the query so both terminal types use the same recipe filter.
    @ModifyExpressionValue(method = "getCraftablesFromGrid", at = @At(value = "INVOKE",
        target = "Lappeng/api/networking/crafting/ICraftingService;getCraftables(Lappeng/api/storage/AEKeyFilter;)Ljava/util/Set;"))
    private Set<AEKey> folkways$filter(Set<AEKey> craftables, @Local IGridNode node) {
        var menu = (MEStorageMenu) (Object) this;
        return menu.getPlayer() instanceof ServerPlayer player
            ? TerminalRecipes.filter(player, node, craftables) : craftables;
    }
}
