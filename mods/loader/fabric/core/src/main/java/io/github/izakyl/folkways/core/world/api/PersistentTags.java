package io.github.izakyl.folkways.core.world.api;

import io.github.izakyl.folkways.core.base.PlatformIds;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.entity.BlockEntity;

public final class PersistentTags {
    private static final AttachmentType<CompoundTag> DATA = AttachmentRegistry.createPersistent(
        PlatformIds.of("folkways_core", "data"), CompoundTag.CODEC);

    public static void install() {
        ServerPlayerEvents.COPY_FROM.register((original, replacement, alive) -> {
            CompoundTag data = existing(original);
            if (data != null && data.contains("PlayerPersisted")) {
                var persisted = data.get("PlayerPersisted");
                get(replacement).put("PlayerPersisted", persisted.copy());
            }
        });
    }

    private PersistentTags() {
    }

    public static CompoundTag get(Entity entity) {
        return entity.getAttachedOrCreate(DATA, CompoundTag::new);
    }

    static CompoundTag existing(Entity entity) {
        return entity.getAttached(DATA);
    }

    public static CompoundTag get(BlockEntity entity) {
        return entity.getAttachedOrCreate(DATA, CompoundTag::new);
    }

    static CompoundTag existing(BlockEntity entity) {
        return entity.getAttached(DATA);
    }
}
