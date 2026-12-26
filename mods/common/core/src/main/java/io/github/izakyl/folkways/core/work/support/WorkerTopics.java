package io.github.izakyl.folkways.core.work.support;

import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.colony.api.ColonyTopics;
import io.github.izakyl.folkways.core.resident.api.Bodies;
import io.github.izakyl.folkways.core.work.api.Worker;
import io.github.izakyl.folkways.core.world.api.WorldPos;
import java.util.List;
import java.util.Set;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;

public final class WorkerTopics {

    private WorkerTopics() {
    }

    public static void items(ServerLevel level, Worker worker, ResourceLocation kind, WorldPos at, List<ItemStack> items) {
        Bodies.of(worker.body()).flatMap(body -> body.colonyId())
            .flatMap(id -> Colonies.of(level.getServer(), id)).ifPresent(colony -> {
                for (ItemStack item : items) {
                    if (!item.isEmpty()) {
                        ColonyTopics.record(colony, level, kind,
                            new ColonyTopics.Content(ColonyTopics.ContentType.ITEM, BuiltInRegistries.ITEM.getKey(item.getItem()), item.getCount()),
                            at, Set.of(worker.resident().id()));
                    }
                }
            });
    }
}
