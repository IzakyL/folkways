package io.github.izakyl.folkways.core.shell.storage.drawers;

import com.jaquadro.minecraft.storagedrawers.block.tile.BlockEntityController;
import com.jaquadro.minecraft.storagedrawers.block.tile.BlockEntityControllerIO;
import io.github.izakyl.folkways.core.shell.mixin.DrawerControllerAccessor;
import io.github.izakyl.folkways.core.shell.mixin.DrawerSlotAccessor;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;

final class DrawerControllers {
    private DrawerControllers() {
    }

    static boolean relay(BlockEntity entity) {
        return entity instanceof BlockEntityControllerIO;
    }

    static BlockEntityController controller(BlockEntity entity) {
        return ((BlockEntityControllerIO) entity).getController();
    }

    static List<?> slots(BlockEntityController controller) {
        return ((DrawerControllerAccessor) controller).folkways$drawerSlots();
    }

    static BlockPos position(Object slot) {
        return ((DrawerSlotAccessor) slot).folkways$position();
    }
}
