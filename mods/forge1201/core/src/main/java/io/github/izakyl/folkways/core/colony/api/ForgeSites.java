package io.github.izakyl.folkways.core.colony.api;

import io.github.izakyl.folkways.core.colony.charter.Charters;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;

// The book's settlements are indexed by the same colony registry as all other claims.
public interface ForgeSites {
    ResourceLocation SITES = new ResourceLocation("folkways_core", "settlement");
    String MARK = "folkways_core:colony";

    UUID id();

    CompoundTag kept(ResourceLocation key);

    void keep(ResourceLocation key, CompoundTag value);

    default UUID owner() {
        return kept(SITES).getUUID("owner");
    }

    default BlockPos center() {
        return BlockPos.of(kept(SITES).getLong("center"));
    }

    default boolean canManage(ServerPlayer player) {
        return player.hasPermissions(2) || Charters.member(player.getServer(), (Colony) this, player.getUUID());
    }

    private static String key(BlockPos pos) {
        return Long.toString(pos.asLong());
    }

    private void update(String section, BlockPos pos, CompoundTag entry) {
        CompoundTag data = kept(SITES);
        CompoundTag entries = data.getCompound(section);
        if (entry == null) {
            entries.remove(key(pos));
        } else {
            entries.put(key(pos), entry);
        }
        data.put(section, entries);
        keep(SITES, data);
    }

    default UUID resident(BlockPos bed) {
        CompoundTag entry = kept(SITES).getCompound("beds").getCompound(key(bed));
        return entry.hasUUID("resident") ? entry.getUUID("resident") : null;
    }

    default void house(BlockPos bed, UUID resident) {
        if (resident == null) {
            update("beds", bed, null);
        } else {
            CompoundTag entry = new CompoundTag();
            entry.putUUID("resident", resident);
            update("beds", bed, entry);
        }
    }

    default Set<BlockPos> chests() {
        Set<BlockPos> sites = new LinkedHashSet<>();
        kept(SITES).getCompound("storage").getAllKeys().stream().mapToLong(Long::parseLong).sorted()
            .forEach(pos -> sites.add(BlockPos.of(pos)));
        return sites;
    }

    default ItemStack target(BlockPos pos) {
        CompoundTag entry = kept(SITES).getCompound("storage").getCompound(key(pos));
        return entry.isEmpty() ? ItemStack.EMPTY : ItemStack.of(entry);
    }

    default boolean hasStorage(ServerLevel level, BlockPos pos) {
        if (!kept(SITES).getCompound("storage").contains(key(pos)) || !level.hasChunkAt(pos)) {
            return false;
        }
        var block = level.getBlockEntity(pos);
        if (!(block instanceof ChestBlockEntity || block instanceof BarrelBlockEntity)) {
            return false;
        }
        CompoundTag data = block.getPersistentData();
        return data.hasUUID(MARK) && id().equals(data.getUUID(MARK));
    }

    default void publishStores(ServerLevel level) {
        ((Colony) this).stores(SITES, level.dimension(), chests().stream()
            .map(pos -> WorldPos.of(level, pos)).toList());
    }

    default boolean register(ServerLevel level, BlockPos pos) {
        if (!level.hasChunkAt(pos) || !Colonies.inRange(center(), pos)) {
            return false;
        }
        var block = level.getBlockEntity(pos);
        if (!(block instanceof ChestBlockEntity || block instanceof BarrelBlockEntity)) {
            return false;
        }
        if (!hasStorage(level, pos)) {
            Colony colony = (Colony) this;
            WorldPos cell = WorldPos.of(level, pos);
            var previous = colony.claimAt(cell);
            if (previous.isPresent() && previous.get().owner().equals(SITES)) {
                colony.release(previous.get().id(), ClaimRelease.GONE);
            }
            if (colony.hold(SITES, new Claimed.Block(cell)).isEmpty()) {
                return false;
            }
            update("storage", pos, new CompoundTag());
            publishStores(level);
        }
        return true;
    }

    default boolean unregister(ServerLevel level, BlockPos pos) {
        if (!kept(SITES).getCompound("storage").contains(key(pos))) {
            return false;
        }
        Colony colony = (Colony) this;
        colony.claimAt(WorldPos.of(level, pos)).filter(claim -> claim.owner().equals(SITES))
            .ifPresent(claim -> colony.release(claim.id(), ClaimRelease.LET_GO));
        update("storage", pos, null);
        publishStores(level);
        return true;
    }

    default boolean stock(ServerLevel level, BlockPos pos, ItemStack target) {
        if (!hasStorage(level, pos)) {
            return false;
        }
        update("storage", pos, target.isEmpty() ? new CompoundTag() : target.save(new CompoundTag()));
        return true;
    }
}
