package io.github.izakyl.folkways.core.shell.storage.sophisticated;

import io.github.izakyl.folkways.core.resident.api.Body;
import java.util.LinkedHashSet;
import java.util.List;
import net.minecraft.world.item.ItemStack;
import net.p3pp3rf1y.sophisticatedbackpacks.init.ModItems;

final class CurioBackpacks {
    private CurioBackpacks() {
    }

    static void add(Body body, List<ItemStack> stacks) {
        var identifiers = new LinkedHashSet<>(top.theillusivec4.curios.api.CuriosApi
            .getItemStackSlots(ModItems.BACKPACK.get().getDefaultInstance(), false).keySet());
        identifiers.add("curio");
        top.theillusivec4.curios.api.CuriosApi.getCuriosInventory(body.mob()).ifPresent(inventory -> {
            for (String identifier : identifiers) {
                inventory.getStacksHandler(identifier).ifPresent(handler -> {
                    for (int slot = 0; slot < handler.getSlots(); slot++) {
                        stacks.add(handler.getStacks().getStackInSlot(slot));
                    }
                });
            }
        });
    }
}
