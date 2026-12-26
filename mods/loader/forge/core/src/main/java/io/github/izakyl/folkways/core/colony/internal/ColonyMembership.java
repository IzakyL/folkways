package io.github.izakyl.folkways.core.colony.internal;

import io.github.izakyl.folkways.core.world.api.BlockEntities;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.world.level.block.entity.BlockEntity;

final class ColonyMembership {
    private static final String MARK = "folkways_core:colony";

    private ColonyMembership() {
    }

    static boolean hasOwner(BlockEntity entity) {
        return BlockEntities.data(entity).hasUUID(MARK);
    }

    static Optional<UUID> owner(BlockEntity entity) {
        return hasOwner(entity) ? Optional.of(entity.getPersistentData().getUUID(MARK)) : Optional.empty();
    }

    static void join(BlockEntity entity, UUID colonyId) {
        entity.getPersistentData().putUUID(MARK, colonyId);
        ColonyMemberWrites.trackMember(entity);
        entity.setChanged();
    }

    static void leave(BlockEntity entity) {
        ColonyMemberWrites.forgetMember(entity);
        entity.getPersistentData().remove(MARK);
        entity.setChanged();
    }
}
