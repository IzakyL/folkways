package io.github.izakyl.folkways.core.shell.golems.resident;

import dev.xkmc.modulargolems.content.entity.common.AbstractGolemEntity;
import dev.xkmc.modulargolems.events.event.GolemCollectInventoryEvent;
import io.github.izakyl.folkways.core.base.PlatformIds;
import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.resident.api.Bodies;
import io.github.izakyl.folkways.core.resident.api.Body;
import io.github.izakyl.folkways.core.world.api.WorldEvents;
import java.util.Optional;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

final class EnrolledGolems {

    private static final TagKey<Item> COMMANDS = TagKey.create(Registries.ITEM,
        PlatformIds.of("modulargolems", "golem_interact"));

    private static final TagKey<Item> RETRIEVES = TagKey.create(Registries.ITEM,
        PlatformIds.of("modulargolems", "holders"));

    private static final ResourceLocation RETRIEVAL_WAND =
        PlatformIds.of("modulargolems", "retrieval_wand");

    private EnrolledGolems() {
    }

    static void onCollectInventory(GolemCollectInventoryEvent event) {
        enrolled(event.getEntity()).ifPresent(body -> event.add(body.pack()));
    }

    static void listen() {
        WorldEvents.afterEntityTick((level, entity) -> tick(entity));
        WorldEvents.onJoin(EnrolledGolems::onJoinLevel);
        WorldEvents.onLeave(EnrolledGolems::onLeaveLevel);
    }

    private static void tick(Entity entity) {
        if (entity instanceof AbstractGolemEntity<?, ?> golem) {
            enrolled(golem).ifPresent(body -> {
                if (colonyRazed(golem, body)) {
                    body.leaveColony();
                    return;
                }
                GolemAi.hold(golem);
                body.locomotion().fit(golem);
            });
        }
    }

    static boolean blocksCommand(Entity target, ItemStack held) {
        return target instanceof AbstractGolemEntity<?, ?> golem && enrolled(golem).isPresent()
            && !held.is(RETRIEVES) && !is(held, RETRIEVAL_WAND) && held.is(COMMANDS);
    }

    private static void onJoinLevel(ServerLevel level, Entity entity) {
        if (!(entity instanceof AbstractGolemEntity<?, ?> golem)) {
            return;
        }
        Body body = enrolled(golem).orElse(null);
        if (body == null) {
            return;
        }
        if (colonyRazed(golem, body)) {
            body.leaveColony();
            return;
        }
        body.colonyId().flatMap(id -> Colonies.of(level.getServer(), id)).ifPresent(colony -> {
            GolemAi.takeOver(golem);
            body.refreshEffects();
            colony.entered(body);
        });
    }

    private static void onLeaveLevel(ServerLevel level, Entity entity) {
        if (!(entity instanceof AbstractGolemEntity<?, ?> golem)) {
            return;
        }
        Body body = enrolled(golem).orElse(null);
        if (body == null) {
            return;
        }
        MinecraftServer server = level.getServer();
        body.colonyId().flatMap(id -> Colonies.of(server, id))
            .ifPresent(colony -> colony.removed(body.id(), golem.getRemovalReason()));
    }

    private static boolean colonyRazed(AbstractGolemEntity<?, ?> golem, Body body) {
        MinecraftServer server = golem.getServer();
        return server != null && body.colonyId().filter(id -> Colonies.razed(server, id)).isPresent();
    }

    private static Optional<Body> enrolled(Entity golem) {
        return Bodies.of(golem).filter(body -> body.colonyId().isPresent());
    }

    private static boolean is(ItemStack stack, ResourceLocation id) {
        return BuiltInRegistries.ITEM.getKey(stack.getItem()).equals(id);
    }
}
