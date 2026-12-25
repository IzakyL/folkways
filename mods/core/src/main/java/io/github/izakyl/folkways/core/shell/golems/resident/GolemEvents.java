package io.github.izakyl.folkways.core.shell.golems.resident;

import dev.xkmc.modulargolems.content.entity.common.AbstractGolemEntity;
import dev.xkmc.modulargolems.events.event.GolemCollectInventoryEvent;
import io.github.izakyl.folkways.core.colony.api.Colonies;
import io.github.izakyl.folkways.core.resident.api.Bodies;
import io.github.izakyl.folkways.core.resident.api.Body;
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
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.living.LivingGetProjectileEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

public final class GolemEvents {

    private static final TagKey<Item> COMMANDS = TagKey.create(Registries.ITEM,
        ResourceLocation.fromNamespaceAndPath("modulargolems", "golem_interact"));

    private static final TagKey<Item> RETRIEVES = TagKey.create(Registries.ITEM,
        ResourceLocation.fromNamespaceAndPath("modulargolems", "holders"));

    private static final ResourceLocation RETRIEVAL_WAND =
        ResourceLocation.fromNamespaceAndPath("modulargolems", "retrieval_wand");

    private GolemEvents() {
    }

    @SubscribeEvent
    public static void onCollectInventory(GolemCollectInventoryEvent event) {
        enrolled(event.getEntity()).ifPresent(body -> event.add(body.pack()));
    }

    // Before the golem's own tick, as a blow it took since the last one may have given it a target.
    @SubscribeEvent
    public static void onBeforeTick(EntityTickEvent.Pre event) {
        if (event.getEntity() instanceof AbstractGolemEntity<?, ?> golem && !golem.level().isClientSide()
            && enrolled(golem).isPresent()) {
            GolemAi.hold(golem);
        }
    }

    @SubscribeEvent
    public static void onEntityTick(EntityTickEvent.Post event) {
        if (event.getEntity() instanceof AbstractGolemEntity<?, ?> golem
            && !golem.level().isClientSide()) {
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

    @SubscribeEvent
    public static void onInteract(PlayerInteractEvent.EntityInteract event) {
        if (!(event.getTarget() instanceof AbstractGolemEntity<?, ?> golem)
            || enrolled(golem).isEmpty()) {
            return;
        }
        // Whatever the player does next, such as opening its equipment or picking it up, meets the golem's own item.
        settle(golem);
        if (event.getItemStack().is(RETRIEVES) || is(event.getItemStack(), RETRIEVAL_WAND)) {
            return;
        }
        if (event.getItemStack().is(COMMANDS)) {
            event.setCanceled(true);
        }
    }

    /** Its slots drop what they hold, or it turns back into an item, so its own item must be back in them. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onDeath(LivingDeathEvent event) {
        settle(event.getEntity());
    }

    /** Nothing else would drop the pack. A golem that turns back into an item keeps it, and drops nothing. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onDrops(LivingDropsEvent event) {
        if (event.getEntity() instanceof AbstractGolemEntity<?, ?> golem && !golem.level().isClientSide()) {
            golemBody(golem).ifPresent(body -> body.pack().dropContents(golem));
        }
    }

    /** What a golem shoots with is Folkways' while it is drawn, and so are its rounds. */
    @SubscribeEvent
    public static void onProjectile(LivingGetProjectileEvent event) {
        if (event.getEntity() instanceof AbstractGolemEntity<?, ?> golem && GolemHands.drawn(golem)) {
            golemBody(golem).ifPresent(body ->
                event.setProjectileItemStack(body.projectile(event.getProjectileWeaponItemStack())));
        }
    }

    @SubscribeEvent
    public static void onTracked(PlayerEvent.StartTracking event) {
        if (event.getTarget() instanceof AbstractGolemEntity<?, ?> golem && event.getEntity() instanceof ServerPlayer player
            && !GolemHands.shown(golem).isEmpty()) {
            golemBody(golem).ifPresent(body -> player.connection.send(body.inHand(GolemHands.shown(golem))));
        }
    }

    @SubscribeEvent
    public static void onJoinLevel(EntityJoinLevelEvent event) {
        if (!(event.getEntity() instanceof AbstractGolemEntity<?, ?> golem)
            || !(event.getLevel() instanceof ServerLevel level)) {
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

    @SubscribeEvent
    public static void onLeaveLevel(EntityLeaveLevelEvent event) {
        if (!(event.getEntity() instanceof AbstractGolemEntity<?, ?> golem)
            || !(event.getLevel() instanceof ServerLevel level)) {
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
