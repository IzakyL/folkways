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
import net.minecraft.server.level.ServerPlayer;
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

    /** Before the golem's own tick, as a blow it took since the last one may have given it a target. */
    static void beforeTick(Entity entity) {
        if (entity instanceof AbstractGolemEntity<?, ?> golem && !golem.level().isClientSide()
            && enrolled(golem).isPresent()) {
            GolemAi.hold(golem);
        }
    }

    private static void tick(Entity entity) {
        if (entity instanceof AbstractGolemEntity<?, ?> golem) {
            enrolled(golem).ifPresent(body -> {
                if (colonyRazed(golem, body)) {
                    body.leaveColony();
                    return;
                }
                GolemAi.hold(golem);
                if (GolemHands.drawn(golem) && GolemHands.attack(golem) == null) {
                    settle(golem);
                }
                body.locomotion().fit(golem);
            });
        }
    }

    /** Whether a player's use of this item on the golem is refused. */
    static boolean interacted(Entity target, ItemStack held) {
        if (!(target instanceof AbstractGolemEntity<?, ?> golem) || enrolled(golem).isEmpty()) {
            return false;
        }
        // Whatever the player does next, such as opening its equipment or picking it up, meets the golem's own item.
        settle(golem);
        return !held.is(RETRIEVES) && !is(held, RETRIEVAL_WAND) && held.is(COMMANDS);
    }

    /** Its slots drop what they hold, or it turns back into an item, so its own item must be back in them. */
    static void died(Entity entity) {
        settle(entity);
    }

    /** Nothing else would drop the pack. A golem that turns back into an item keeps it, and drops nothing. */
    static void dropped(Entity entity) {
        if (entity instanceof AbstractGolemEntity<?, ?> golem && !golem.level().isClientSide()) {
            golemBody(golem).ifPresent(body -> body.pack().dropContents(golem));
        }
    }

    /** What a golem shoots with is Folkways' while it is drawn, and so are its rounds. */
    static Optional<ItemStack> projectile(Entity entity, ItemStack weapon) {
        return entity instanceof AbstractGolemEntity<?, ?> golem && GolemHands.drawn(golem)
            ? golemBody(golem).map(body -> body.projectile(weapon)) : Optional.empty();
    }

    static void tracked(Entity target, ServerPlayer player) {
        if (target instanceof AbstractGolemEntity<?, ?> golem && !GolemHands.shown(golem).isEmpty()) {
            golemBody(golem).ifPresent(body -> player.connection.send(body.inHand(GolemHands.shown(golem))));
        }
    }

    private static void onJoinLevel(ServerLevel level, Entity entity) {
        if (!(entity instanceof AbstractGolemEntity<?, ?> golem)) {
            return;
        }
        // Saved or picked up with a drawn weapon: no attack survives that, so each item goes back where it belongs.
        if (GolemHands.drawn(golem)) {
            settle(golem);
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

    private static void settle(Entity entity) {
        if (entity instanceof AbstractGolemEntity<?, ?> golem) {
            golemBody(golem).ifPresent(GolemBody::settle);
        }
    }

    private static Optional<GolemBody> golemBody(AbstractGolemEntity<?, ?> golem) {
        return Bodies.of(golem).filter(GolemBody.class::isInstance).map(GolemBody.class::cast);
    }

    private static Optional<Body> enrolled(Entity golem) {
        return Bodies.of(golem).filter(body -> body.colonyId().isPresent());
    }

    private static boolean is(ItemStack stack, ResourceLocation id) {
        return BuiltInRegistries.ITEM.getKey(stack.getItem()).equals(id);
    }
}
