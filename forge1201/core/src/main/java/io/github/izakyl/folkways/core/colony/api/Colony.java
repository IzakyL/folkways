package io.github.izakyl.folkways.core.colony.api;

import io.github.izakyl.folkways.core.base.persist.Reader;
import io.github.izakyl.folkways.core.base.persist.Writer;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;

public final class Colony {
    private static final String MARK = "folkways_core:colony";

    private final UUID id;
    private final UUID owner;
    private final BlockPos center;
    private final Runnable changed;
    private final Map<BlockPos, ItemStack> storage = new LinkedHashMap<>();
    private final Map<BlockPos, UUID> residents = new LinkedHashMap<>();

    Colony(UUID id, UUID owner, BlockPos center, Runnable changed) {
        this.id = id;
        this.owner = owner;
        this.center = center.immutable();
        this.changed = changed;
    }

    public UUID id() {
        return id;
    }

    public UUID owner() {
        return owner;
    }

    public BlockPos center() {
        return center;
    }

    public boolean canManage(ServerPlayer player) {
        return player.hasPermissions(2) || owner.equals(player.getUUID());
    }

    public UUID resident(BlockPos bed) {
        return residents.get(bed);
    }

    public void house(BlockPos bed, UUID resident) {
        if (resident == null) {
            residents.remove(bed);
        } else {
            residents.put(bed.immutable(), resident);
        }
        changed.run();
    }

    public Set<BlockPos> chests() {
        return Collections.unmodifiableSet(storage.keySet());
    }

    public ItemStack target(BlockPos pos) {
        return storage.getOrDefault(pos, ItemStack.EMPTY).copy();
    }

    // A chest placed where an old one stood does not inherit its registration.
    public boolean hasStorage(ServerLevel level, BlockPos pos) {
        if (!storage.containsKey(pos) || !level.hasChunkAt(pos)) {
            return false;
        }
        var block = level.getBlockEntity(pos);
        if (!(block instanceof ChestBlockEntity || block instanceof BarrelBlockEntity)) {
            return false;
        }
        CompoundTag data = block.getPersistentData();
        return data.hasUUID(MARK) && id.equals(data.getUUID(MARK));
    }

    public boolean register(ServerLevel level, BlockPos pos) {
        if (!level.hasChunkAt(pos) || !Colonies.inRange(center, pos)) {
            return false;
        }
        var block = level.getBlockEntity(pos);
        if (!(block instanceof ChestBlockEntity || block instanceof BarrelBlockEntity)) {
            return false;
        }
        if (!hasStorage(level, pos)) {
            storage.put(pos.immutable(), ItemStack.EMPTY);
            block.getPersistentData().putUUID(MARK, id);
            block.setChanged();
            changed.run();
        }
        return true;
    }

    public boolean unregister(ServerLevel level, BlockPos pos) {
        if (hasStorage(level, pos)) {
            var block = level.getBlockEntity(pos);
            block.getPersistentData().remove(MARK);
            block.setChanged();
        }
        if (storage.remove(pos) == null) {
            return false;
        }
        changed.run();
        return true;
    }

    public boolean stock(ServerLevel level, BlockPos pos, ItemStack target) {
        if (!hasStorage(level, pos)) {
            return false;
        }
        storage.put(pos.immutable(), target.copy());
        changed.run();
        return true;
    }

    CompoundTag save() {
        return Writer.of()
            .uuid("id", id)
            .uuid("owner", owner)
            .blockPos("center", center)
            .children("storage", storage.entrySet(), entry -> {
                Writer site = Writer.of().blockPos("pos", entry.getKey());
                if (!entry.getValue().isEmpty()) {
                    site.blob("target", entry.getValue().save(new CompoundTag()));
                }
                return site.tag();
            })
            .children("beds", residents.entrySet(), entry -> Writer.of()
                .blockPos("pos", entry.getKey()).uuid("resident", entry.getValue()).tag())
            .tag();
    }

    static Colony load(Reader raw, Runnable changed) {
        Colony colony = new Colony(raw.uuid("id").orElseThrow(), raw.uuid("owner").orElseThrow(),
            raw.blockPos("center").orElseThrow(), changed);
        for (Reader site : raw.requiredChildren("storage")) {
            ItemStack target = site.blob("target").map(ItemStack::of).orElse(ItemStack.EMPTY);
            colony.storage.put(site.blockPos("pos").orElseThrow(), target);
        }
        for (Reader bed : raw.requiredChildren("beds")) {
            colony.residents.put(bed.blockPos("pos").orElseThrow(), bed.uuid("resident").orElseThrow());
        }
        return colony;
    }
}
