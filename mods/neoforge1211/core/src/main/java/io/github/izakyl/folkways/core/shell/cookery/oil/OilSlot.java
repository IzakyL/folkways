package io.github.izakyl.folkways.core.shell.cookery.oil;

import com.github.ysbbbbbb.kaleidoscopecookery.blockentity.decoration.OilPotBlockEntity;
import java.util.Optional;
import net.neoforged.neoforge.items.IItemHandlerModifiable;

record OilSlot(IItemHandlerModifiable handler) {
    static Optional<OilSlot> of(OilPotBlockEntity pot) {
        return pot.createHandler() instanceof IItemHandlerModifiable handler
            ? Optional.of(new OilSlot(handler)) : Optional.empty();
    }
}
