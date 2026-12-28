package io.github.izakyl.folkways.core.colony.internal;

import io.github.izakyl.folkways.core.base.PlatformIds;
import java.util.Optional;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerBlockEntityEvents;
import net.minecraft.core.UUIDUtil;
import net.minecraft.world.level.block.entity.BlockEntity;

public final class ColonyMembership {
    private static final AttachmentType<UUID> COLONY_MEMBER = AttachmentRegistry.createPersistent(
        PlatformIds.of("folkways_core", "colony_member"), UUIDUtil.CODEC);

    private ColonyMembership() {
    }

    public static void install() {
        ServerBlockEntityEvents.BLOCK_ENTITY_LOAD.register((entity, level) -> ColonyMemberWrites.trackMember(entity));
        ServerBlockEntityEvents.BLOCK_ENTITY_UNLOAD.register((entity, level) -> ColonyMemberWrites.forgetMember(entity));
    }

    static boolean hasOwner(BlockEntity entity) {
        return entity.hasAttached(COLONY_MEMBER);
    }

    static Optional<UUID> owner(BlockEntity entity) {
        return Optional.ofNullable(entity.getAttached(COLONY_MEMBER));
    }

    static void join(BlockEntity entity, UUID colonyId) {
        entity.setAttached(COLONY_MEMBER, colonyId);
        ColonyMemberWrites.trackMember(entity);
    }

    static void leave(BlockEntity entity) {
        ColonyMemberWrites.forgetMember(entity);
        entity.removeAttached(COLONY_MEMBER);
    }
}
