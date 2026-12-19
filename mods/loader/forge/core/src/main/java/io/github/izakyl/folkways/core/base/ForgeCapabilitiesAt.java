package io.github.izakyl.folkways.core.base;

import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraftforge.common.capabilities.Capability;

public final class ForgeCapabilitiesAt {
    private ForgeCapabilitiesAt() {
    }

    @Nullable
    public static <T> T get(ServerLevel level, Capability<T> kind, BlockPos pos, @Nullable Direction side) {
        if (!level.isLoaded(pos)) {
            return null;
        }
        var entity = level.getBlockEntity(pos);
        return entity == null || entity.isRemoved() ? null : entity.getCapability(kind, side).orElse(null);
    }
}
