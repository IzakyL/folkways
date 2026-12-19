package io.github.izakyl.folkways.core.shell.tacz;

import io.github.izakyl.folkways.core.combat.api.WeaponHands;
import net.neoforged.neoforge.items.IItemHandler;

public final class TaczAmmoInventory extends LooseRounds implements IItemHandler {
    public TaczAmmoInventory(WeaponHands body) {
        super(body);
    }
}
