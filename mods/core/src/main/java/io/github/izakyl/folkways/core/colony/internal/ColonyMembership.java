package io.github.izakyl.folkways.core.colony.internal;

import io.github.izakyl.folkways.core.resident.internal.FolkwaysAttachments;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.world.level.block.entity.BlockEntity;

final class ColonyMembership {
    private ColonyMembership() {
    }

    static boolean hasOwner(BlockEntity entity) {
        return entity.hasAttachments() && entity.hasData(FolkwaysAttachments.COLONY_MEMBER);
    }

    public static Optional<UUID> owner(BlockEntity blockEntity) {
        Optional<UUID> stored = blockEntity.getExistingDataOrNull(FolkwaysAttachments.COLONY_MEMBER);
        return stored == null ? Optional.empty() : stored;
    }

    public static void join(BlockEntity blockEntity, UUID colonyId) {
        blockEntity.setData(FolkwaysAttachments.COLONY_MEMBER, Optional.of(colonyId));
    }

    public static void leave(BlockEntity blockEntity) {
        blockEntity.removeData(FolkwaysAttachments.COLONY_MEMBER);
    }
}
