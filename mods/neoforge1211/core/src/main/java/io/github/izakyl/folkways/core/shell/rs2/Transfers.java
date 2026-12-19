package io.github.izakyl.folkways.core.shell.rs2;

import com.refinedmods.refinedstorage.api.core.Action;
import com.refinedmods.refinedstorage.api.resource.ResourceKey;
import com.refinedmods.refinedstorage.api.storage.Actor;
import com.refinedmods.refinedstorage.api.storage.Storage;
import com.refinedmods.refinedstorage.common.support.resource.ItemResource;
import io.github.izakyl.folkways.core.facility.api.control.Pull;
import io.github.izakyl.folkways.core.facility.api.control.Room;
import io.github.izakyl.folkways.core.facility.api.control.TransferResult;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;

final class Transfers extends TransferBatch<ResourceKey, ItemResource> {
    private final Storage storage;
    private final Actor actor;

    private Transfers(Storage storage, Actor actor) {
        super(ItemResource.class, true);
        this.storage = storage;
        this.actor = actor;
    }

    static TransferResult take(ServerLevel level, BlockPos pos, Storage storage, Actor actor,
                               List<Pull> requested, Predicate<ItemResource> allowed, boolean simulate) {
        return new Transfers(storage, actor).take(level, pos, requested, allowed, simulate);
    }

    static TransferResult put(ServerLevel level, BlockPos pos, Storage storage, Actor actor,
                              List<ItemStack> goods, Room.Pool room, boolean simulate) {
        return new Transfers(storage, actor).put(level, pos, goods, room, simulate);
    }

    @Override
    ItemResource key(ItemStack stack) {
        return ItemResource.ofItemStack(stack);
    }

    @Override
    ItemStack stack(ItemResource item, int count) {
        return item.toItemStack(count);
    }

    @Override
    long insert(ResourceKey resource, long count, boolean simulate) {
        return storage.insert(resource, count, simulate ? Action.SIMULATE : Action.EXECUTE, actor);
    }

    @Override
    long extract(ResourceKey resource, long count, boolean simulate) {
        return storage.extract(resource, count, simulate ? Action.SIMULATE : Action.EXECUTE, actor);
    }

    @Override
    Map<ResourceKey, Long> snapshot() {
        Map<ResourceKey, Long> contents = new LinkedHashMap<>();
        for (var entry : storage.getAll()) {
            if (entry.amount() > 0) {
                contents.merge(entry.resource(), entry.amount(), Math::addExact);
            }
        }
        return contents;
    }
}
